#!/usr/bin/env python3
"""
ETL agendado fora do celular para gerar snapshots leves com data UTC e SHA-256.

- Somente biblioteca padrão Python (zero dependências externas).
- Zero mocks / zero fallback silencioso: se uma fonte falhar, registra status="error"
  com a causa real (e sai com código != 0 quando --strict é usado).
- Saída RFC 7946 (GeoJSON sem membro 'crs' depreciado) + manifest.json auditável.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

MANIFEST_SCHEMA = "matriz-br.snapshot-manifest/v1"
OVERPASS_URL = "https://overpass-api.de/api/interpreter"
ANEEL_CKAN_PACKAGE_URL = (
    "https://dadosabertos.aneel.gov.br/api/3/action/package_show"
    "?id=siga-sistema-de-informacoes-de-geracao-da-aneel"
)
OSM_ATTRIBUTION = "© contribuidores do OpenStreetMap (ODbL 1.0)"
USER_AGENT = "EnergiaGW-MatrizBR-SnapshotETL/1.0"

OVERPASS_QUERIES: dict[str, dict[str, str]] = {
    "overpass_etanolduto": {
        "file": "infra_etanolduto.geojson",
        "license": "ODbL 1.0",
        "attribution": OSM_ATTRIBUTION,
        "verification_status": "UNVERIFIED",
        "query": (
            '[out:json][timeout:180];area["ISO3166-1"="BR"][admin_level=2]->.br;'
            '('
            'nw["man_made"="pipeline"]["substance"~"ethanol|alcohol",i](area.br);'
            'nw["man_made"="pipeline"]["operator"~"Logum",i](area.br);'
            'nw["man_made"="pipeline"]["description"~"alcoolduto|etanol",i](area.br);'
            ');out tags geom;'
        ),
    },
    "overpass_duto_eixo_sp": {
        "file": "infra_duto_eixo_sp.geojson",
        "license": "ODbL 1.0",
        "attribution": OSM_ATTRIBUTION,
        "verification_status": "UNVERIFIED",
        "query": (
            '[out:json][timeout:120];'
            'way["man_made"="pipeline"](-23.8,-48.2,-20.5,-45.5);'
            'out tags geom;'
        ),
    },
}


def sha256_bytes(payload: bytes) -> str:
    return hashlib.sha256(payload).hexdigest()


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def overpass_to_geojson(
    raw_overpass: dict[str, Any],
    source_name: str,
    generated_at_utc: str,
) -> dict[str, Any]:
    """Converte elementos Overpass (out tags geom) em FeatureCollection RFC 7946."""
    features: list[dict[str, Any]] = []
    for el in raw_overpass.get("elements", []):
        if not isinstance(el, dict):
            continue
        el_type = el.get("type")
        geom: dict[str, Any] | None = None
        if el_type == "node" and "lon" in el and "lat" in el:
            geom = {"type": "Point", "coordinates": [float(el["lon"]), float(el["lat"])]}
        elif el_type == "way" and isinstance(el.get("geometry"), list) and len(el["geometry"]) >= 2:
            coords = [
                [float(pt["lon"]), float(pt["lat"])]
                for pt in el["geometry"]
                if isinstance(pt, dict) and "lon" in pt and "lat" in pt
            ]
            if len(coords) >= 2:
                geom = {"type": "LineString", "coordinates": coords}
        if geom is None:
            continue
        tags = el.get("tags") if isinstance(el.get("tags"), dict) else {}
        props = {
            "osm_type": el_type,
            "osm_id": el.get("id"),
            "name": tags.get("name") or tags.get("description") or "",
            "operator": tags.get("operator", ""),
            "substance": tags.get("substance", ""),
            "source_name": source_name,
            "verification_status": "UNVERIFIED",
            "license": "ODbL 1.0",
            "generated_at_utc": generated_at_utc,
        }
        features.append({"type": "Feature", "geometry": geom, "properties": props})

    return {
        "type": "FeatureCollection",
        "metadata": {
            "source": source_name,
            "attribution": OSM_ATTRIBUTION,
            "license": "ODbL 1.0",
            "verification_status": "UNVERIFIED",
            "generated_at_utc": generated_at_utc,
            "overpass_remark": raw_overpass.get("remark"),
            "feature_count": len(features),
        },
        "features": features,
    }


def _http_get_json(url: str, timeout: int = 60) -> dict[str, Any]:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def _http_post_overpass(query: str, timeout: int = 190) -> dict[str, Any]:
    body = urllib.parse.urlencode({"data": query}).encode("utf-8")
    req = urllib.request.Request(
        OVERPASS_URL,
        data=body,
        headers={"User-Agent": USER_AGENT, "Accept": "application/json"},
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def write_artifact_file(out_dir: Path, filename: str, payload: dict[str, Any]) -> tuple[bytes, str]:
    out_dir.mkdir(parents=True, exist_ok=True)
    raw = (json.dumps(payload, ensure_ascii=False, separators=(",", ":"), sort_keys=True) + "\n").encode("utf-8")
    digest = sha256_bytes(raw)
    (out_dir / filename).write_bytes(raw)
    (out_dir / f"{filename}.sha256").write_text(f"{digest}  {filename}\n", encoding="utf-8")
    return raw, digest


def build_manifest(artifacts: list[dict[str, Any]], generated_at_utc: str) -> dict[str, Any]:
    ok_count = sum(1 for a in artifacts if a.get("status") == "ok")
    err_count = sum(1 for a in artifacts if a.get("status") != "ok")
    return {
        "schema": MANIFEST_SCHEMA,
        "generated_at_utc": generated_at_utc,
        "ok_count": ok_count,
        "error_count": err_count,
        "artifacts": artifacts,
    }


def verify_manifest(manifest_dir: Path) -> tuple[bool, list[str]]:
    manifest_path = manifest_dir / "manifest.json"
    if not manifest_path.exists():
        return False, ["manifest.json ausente"]
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    errors: list[str] = []
    if manifest.get("schema") != MANIFEST_SCHEMA:
        errors.append(f"schema inválido: {manifest.get('schema')}")
    for art in manifest.get("artifacts", []):
        if art.get("status") != "ok":
            continue
        file_name = art.get("file")
        expected = art.get("sha256")
        fpath = manifest_dir / str(file_name)
        if not fpath.exists():
            errors.append(f"arquivo ausente: {file_name}")
            continue
        actual = sha256_bytes(fpath.read_bytes())
        if actual != expected:
            errors.append(f"SHA-256 divergente em {file_name}: esperado {expected}, obtido {actual}")
    return len(errors) == 0, errors


def collect_overpass_source(name: str, out_dir: Path, generated_at_utc: str) -> dict[str, Any]:
    spec = OVERPASS_QUERIES[name]
    try:
        raw_overpass = _http_post_overpass(spec["query"])
        geojson = overpass_to_geojson(raw_overpass, name, generated_at_utc)
        raw_bytes, digest = write_artifact_file(out_dir, spec["file"], geojson)
        return {
            "name": name,
            "file": spec["file"],
            "status": "ok",
            "record_count": len(geojson["features"]),
            "bytes": len(raw_bytes),
            "sha256": digest,
            "source_url": OVERPASS_URL,
            "license": spec["license"],
            "verification_status": spec["verification_status"],
            "remark": raw_overpass.get("remark"),
            "error_message": None,
        }
    except Exception as exc:  # pragma: no cover - network path
        return {
            "name": name,
            "file": spec["file"],
            "status": "error",
            "record_count": None,
            "bytes": None,
            "sha256": None,
            "source_url": OVERPASS_URL,
            "license": spec["license"],
            "verification_status": spec["verification_status"],
            "remark": None,
            "error_message": f"{type(exc).__name__}: {exc}",
        }


def collect_aneel_siga_metadata(out_dir: Path, generated_at_utc: str) -> dict[str, Any]:
    """Coleta metadados oficiais do pacote SIGA na API CKAN da ANEEL (sem UUID fixo)."""
    filename = "aneel_siga_catalog.json"
    try:
        data = _http_get_json(ANEEL_CKAN_PACKAGE_URL, timeout=45)
        result = data.get("result") if isinstance(data, dict) else None
        if not isinstance(result, dict):
            raise ValueError("Resposta CKAN da ANEEL sem objeto 'result'")
        resources = []
        for res in result.get("resources", []):
            if not isinstance(res, dict):
                continue
            resources.append({
                "id": res.get("id"),
                "name": res.get("name"),
                "format": res.get("format"),
                "url": res.get("url"),
                "last_modified": res.get("last_modified"),
                "size": res.get("size"),
            })
        payload = {
            "source": "aneel_siga_ckan",
            "generated_at_utc": generated_at_utc,
            "package_name": result.get("name"),
            "metadata_modified": result.get("metadata_modified"),
            "verification_status": "OFFICIAL_PUBLIC",
            "license": result.get("license_title") or "Dados Abertos ANEEL",
            "resource_count": len(resources),
            "resources": resources,
        }
        raw_bytes, digest = write_artifact_file(out_dir, filename, payload)
        return {
            "name": "aneel_siga_catalog",
            "file": filename,
            "status": "ok",
            "record_count": len(resources),
            "bytes": len(raw_bytes),
            "sha256": digest,
            "source_url": ANEEL_CKAN_PACKAGE_URL,
            "license": payload["license"],
            "verification_status": "OFFICIAL_PUBLIC",
            "remark": None,
            "error_message": None,
        }
    except Exception as exc:  # pragma: no cover - network path
        return {
            "name": "aneel_siga_catalog",
            "file": filename,
            "status": "error",
            "record_count": None,
            "bytes": None,
            "sha256": None,
            "source_url": ANEEL_CKAN_PACKAGE_URL,
            "license": "Dados Abertos ANEEL",
            "verification_status": "OFFICIAL_PUBLIC",
            "remark": None,
            "error_message": f"{type(exc).__name__}: {exc}",
        }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Gera snapshots leves com SHA-256 e manifest.json.")
    parser.add_argument("--out-dir", default="dist/snapshots")
    parser.add_argument(
        "--sources",
        default="overpass_etanolduto,overpass_duto_eixo_sp,aneel_siga_catalog",
        help="Lista separada por vírgula",
    )
    parser.add_argument("--strict", action="store_true", help="Sai com erro se qualquer fonte falhar.")
    parser.add_argument("--verify", action="store_true", help="Apenas valida manifest.json existente.")
    args = parser.parse_args(argv)

    out_dir = Path(args.out_dir)
    if args.verify:
        ok, errs = verify_manifest(out_dir)
        print(json.dumps({"valid": ok, "errors": errs}, ensure_ascii=False, indent=2))
        return 0 if ok else 1

    generated_at_utc = utc_now_iso()
    requested = [s.strip() for s in args.sources.split(",") if s.strip()]
    artifacts: list[dict[str, Any]] = []
    for name in requested:
        if name in OVERPASS_QUERIES:
            artifacts.append(collect_overpass_source(name, out_dir, generated_at_utc))
        elif name == "aneel_siga_catalog":
            artifacts.append(collect_aneel_siga_metadata(out_dir, generated_at_utc))
        else:
            artifacts.append({
                "name": name,
                "file": None,
                "status": "error",
                "record_count": None,
                "bytes": None,
                "sha256": None,
                "source_url": None,
                "license": None,
                "verification_status": None,
                "remark": None,
                "error_message": f"Fonte desconhecida: {name}",
            })

    manifest = build_manifest(artifacts, generated_at_utc)
    _, manifest_sha = write_artifact_file(out_dir, "manifest.json", manifest)
    print(json.dumps({"manifest_sha256": manifest_sha, **manifest}, ensure_ascii=False, indent=2))

    if args.strict and manifest["error_count"] > 0:
        return 1
    if manifest["ok_count"] == 0:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
