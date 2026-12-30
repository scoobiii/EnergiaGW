#!/usr/bin/env python3
"""
ETL e parser em Python puro (apenas stdlib) para dutos de etanol (.geojson ou .shp/.dbf).

Projetado para ser reutilizado diretamente no repositório `energy-data-br` sem
dependências externas, respeitando a EnergiaGW SI v1.0.0:
  - Sem valores fictícios para operador, situação ou datum.
  - Valida faixa de coordenadas EPSG:4326 e lê arquivo .prj quando presente.
  - Lê geometrias PolyLine (3), PolyLineZ (13), PolyLineM (23) e Null (0).
  - Lê atributos reais do arquivo .dbf (dBASE III) preservando alinhamento 1:1.
  - Registra proveniência (fonte, licença, sha256_arquivo, sha256_registro).
  - Inclui cálculo real de distância mínima (km) ponto -> segmento de duto.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import sqlite3
import struct
import sys
from pathlib import Path
from typing import Any

SCHEMA_SQL = """
CREATE TABLE IF NOT EXISTS dutos_etanol (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    nome TEXT NOT NULL,
    operador TEXT,
    origem TEXT,
    destino TEXT,
    extensao_fonte_km REAL,
    extensao_haversine_km REAL NOT NULL,
    situacao TEXT NOT NULL DEFAULT 'A_CONFIRMAR',
    datum TEXT NOT NULL,
    fonte TEXT NOT NULL,
    licenca TEXT NOT NULL,
    arquivo_origem TEXT NOT NULL,
    arquivo_sha256 TEXT NOT NULL,
    geojson_geometry TEXT NOT NULL,
    sha256_hash TEXT UNIQUE NOT NULL,
    atualizado_em TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
"""

POLYLINE_TYPES = {3, 13, 23}  # PolyLine, PolyLineZ, PolyLineM
EARTH_RADIUS_KM = 6371.0088


def _sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def _parse_float_ptbr(value: Any) -> float | None:
    if value is None:
        return None
    if isinstance(value, (int, float)):
        return float(value)
    text = str(value).strip()
    if not text:
        return None
    if "," in text and "." not in text:
        text = text.replace(",", ".")
    elif "," in text and "." in text:
        text = text.replace(".", "").replace(",", ".")
    try:
        return float(text)
    except ValueError:
        return None


def _detect_datum(prj_path: Path | None) -> tuple[str, bool]:
    """Lê o .prj quando existir e retorna (rótulo_datum, é_geográfico_compatível_wgs84)."""
    if prj_path is None or not prj_path.exists():
        return "NAO_INFORMADO", False
    wkt = prj_path.read_text(encoding="utf-8", errors="replace").upper()
    if "PROJCS[" in wkt or "PROJECTION[" in wkt:
        return f"PROJETADO_NAO_EPSG4326 ({prj_path.name})", False
    if "SIRGAS" in wkt and "2000" in wkt:
        return "SIRGAS2000 (EPSG:4674)", True
    if "WGS_1984" in wkt or "WGS 84" in wkt or "4326" in wkt:
        return "WGS84 (EPSG:4326)", True
    if "SAD_1969" in wkt or "SAD69" in wkt or "SOUTH_AMERICAN_DATUM_1969" in wkt:
        return "SAD69 (requer reprojecao ~60m)", False
    return f"DESCONHECIDO ({prj_path.name})", False


def _validate_lon_lat(lon: float, lat: float) -> None:
    if not (math.isfinite(lon) and math.isfinite(lat)):
        raise ValueError(f"Coordenada não finita: ({lon}, {lat})")
    if not (-180.0 <= lon <= 180.0 and -90.0 <= lat <= 90.0):
        raise ValueError(
            f"Coordenada fora de EPSG:4326/SIRGAS2000: ({lon}, {lat}). "
            "Se o shapefile estiver em UTM/projetado, reprojete para EPSG:4326 antes de ingerir."
        )


def parse_dbf_records(dbf_path: Path) -> list[dict[str, Any]]:
    """Lê registros dBASE III (.dbf) em stdlib pura, preservando índice 1:1 com o .shp."""
    with dbf_path.open("rb") as f:
        header = f.read(32)
        if len(header) < 32:
            raise ValueError(f"Cabeçalho DBF inválido/truncado: {dbf_path}")
        num_records, header_len, record_len = struct.unpack("<IHH", header[4:12])

        fields: list[tuple[str, str, int, int]] = []
        while True:
            desc = f.read(32)
            if not desc:
                raise ValueError("Cabeçalho DBF truncado nos descritores de campo.")
            if desc[0] == 0x0D:
                break
            raw_name = desc[:11].split(b"\x00", 1)[0]
            name = raw_name.decode("ascii", errors="replace").strip()
            field_type = chr(desc[11])
            field_len = desc[16]
            decimal_count = desc[17]
            fields.append((name, field_type, field_len, decimal_count))

        f.seek(header_len)
        records: list[dict[str, Any]] = []
        for _ in range(num_records):
            row_bytes = f.read(record_len)
            if len(row_bytes) < record_len:
                raise ValueError("Registro DBF truncado.")
            is_deleted = row_bytes[0:1] == b"*"
            pos = 1
            row: dict[str, Any] = {"__deleted__": is_deleted}
            for name, field_type, field_len, _ in fields:
                raw_val = row_bytes[pos : pos + field_len]
                pos += field_len
                try:
                    text = raw_val.decode("utf-8").strip()
                except UnicodeDecodeError:
                    text = raw_val.decode("cp1252", errors="replace").strip()
                if field_type in ("N", "F"):
                    row[name] = _parse_float_ptbr(text)
                else:
                    row[name] = text if text else None
            records.append(row)
        return records


def parse_shapefile_polylines(shp_path: Path) -> tuple[list[dict[str, Any]], str]:
    """Lê geometrias PolyLine/Z/M de um .shp e acopla atributos do .dbf quando existir."""
    dbf_path = shp_path.with_suffix(".dbf")
    prj_path = shp_path.with_suffix(".prj")

    datum, prj_ok = _detect_datum(prj_path if prj_path.exists() else None)
    if prj_path.exists() and not prj_ok:
        raise ValueError(f"CRS incompatível para ingestão direta: {datum}")

    dbf_records = parse_dbf_records(dbf_path) if dbf_path.exists() else None
    features: list[dict[str, Any]] = []

    with shp_path.open("rb") as f:
        main_header = f.read(100)
        if len(main_header) < 100:
            raise ValueError(f"Cabeçalho SHP inválido/truncado: {shp_path}")
        file_code = struct.unpack(">i", main_header[:4])[0]
        if file_code != 9994:
            raise ValueError(f"File code SHP inválido ({file_code}, esperado 9994).")

        idx = 0
        while True:
            rec_header = f.read(8)
            if not rec_header:
                break
            if len(rec_header) < 8:
                raise ValueError("Cabeçalho de registro SHP truncado.")
            _, content_len_words = struct.unpack(">ii", rec_header)
            byte_len = content_len_words * 2
            content = f.read(byte_len)
            if len(content) < byte_len or len(content) < 4:
                raise ValueError("Conteúdo de registro SHP truncado.")

            shape_type = struct.unpack("<i", content[:4])[0]
            props = {}
            if dbf_records is not None and idx < len(dbf_records):
                props = dict(dbf_records[idx])
            idx += 1

            if props.pop("__deleted__", False):
                continue
            if shape_type == 0:  # Null shape (mantém alinhamento 1:1 com DBF)
                continue
            if shape_type not in POLYLINE_TYPES:
                continue
            if len(content) < 44:
                raise ValueError(f"Registro PolyLine truncado ({len(content)} bytes).")

            num_parts, num_points = struct.unpack("<ii", content[36:44])
            parts_end = 44 + (num_parts * 4)
            points_end = parts_end + (num_points * 16)
            if points_end > len(content):
                raise ValueError("Tabela de vértices PolyLine excede tamanho do registro.")

            parts = struct.unpack(f"<{num_parts}i", content[44:parts_end])
            points: list[list[float]] = []
            offset = parts_end
            for _ in range(num_points):
                lon, lat = struct.unpack("<dd", content[offset : offset + 16])
                _validate_lon_lat(lon, lat)
                points.append([round(lon, 6), round(lat, 6)])
                offset += 16

            lines: list[list[list[float]]] = []
            for i in range(num_parts):
                start = parts[i]
                end = parts[i + 1] if i + 1 < num_parts else num_points
                segment = points[start:end]
                if len(segment) >= 2:
                    lines.append(segment)
            if not lines:
                continue

            geom = (
                {"type": "LineString", "coordinates": lines[0]}
                if len(lines) == 1
                else {"type": "MultiLineString", "coordinates": lines}
            )
            features.append({"type": "Feature", "geometry": geom, "properties": props})

    if dbf_records is not None and idx != len(dbf_records):
        raise ValueError(
            f"Desalinhamento SHP ({idx} registros) vs DBF ({len(dbf_records)} registros)."
        )

    return features, datum


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2.0 * EARTH_RADIUS_KM * math.asin(min(1.0, math.sqrt(a)))


def geometry_length_km(geometry: dict[str, Any]) -> float:
    """Calcula extensão geodésica aproximada (Haversine) de LineString ou MultiLineString."""
    gtype = geometry.get("type")
    coords = geometry.get("coordinates") or []
    lines = [coords] if gtype == "LineString" else coords if gtype == "MultiLineString" else []
    total = 0.0
    for line in lines:
        for i in range(len(line) - 1):
            lon1, lat1 = line[i][0], line[i][1]
            lon2, lat2 = line[i + 1][0], line[i + 1][1]
            total += haversine_km(lat1, lon1, lat2, lon2)
    return round(total, 4)


def min_distance_to_geometry_km(lat: float, lon: float, geometry: dict[str, Any]) -> float:
    """Distância mínima (km) de um ponto WGS84 até um LineString/MultiLineString (projeção local)."""
    gtype = geometry.get("type")
    coords = geometry.get("coordinates") or []
    lines = [coords] if gtype == "LineString" else coords if gtype == "MultiLineString" else []
    best = float("inf")
    cos_lat = math.cos(math.radians(lat))

    for line in lines:
        for i in range(len(line) - 1):
            lon1, lat1 = line[i][0], line[i][1]
            lon2, lat2 = line[i + 1][0], line[i + 1][1]
            ax, ay = (lon1 - lon) * cos_lat, lat1 - lat
            bx, by = (lon2 - lon) * cos_lat, lat2 - lat
            dx, dy = bx - ax, by - ay
            denom = dx * dx + dy * dy
            t = 0.0 if denom == 0.0 else max(0.0, min(1.0, -(ax * dx + ay * dy) / denom))
            proj_lon = lon1 + t * (lon2 - lon1)
            proj_lat = lat1 + t * (lat2 - lat1)
            d = haversine_km(lat, lon, proj_lat, proj_lon)
            if d < best:
                best = d
    return best


def _extract_prop(props: dict[str, Any], *keys: str) -> Any:
    lower_map = {str(k).lower(): v for k, v in props.items()}
    for key in keys:
        val = lower_map.get(key.lower())
        if val is not None and str(val).strip() != "":
            return val
    return None


def _validate_geojson_geometry(geometry: dict[str, Any]) -> None:
    gtype = geometry.get("type")
    coords = geometry.get("coordinates")
    if gtype not in ("LineString", "MultiLineString") or not coords:
        raise ValueError(f"Geometria não suportada para duto: {gtype}")
    lines = [coords] if gtype == "LineString" else coords
    for line in lines:
        for pt in line:
            if not isinstance(pt, (list, tuple)) or len(pt) < 2:
                raise ValueError(f"Vértice inválido: {pt}")
            _validate_lon_lat(float(pt[0]), float(pt[1]))


def ingest_dutos(
    file_path: str | Path,
    db_path: str | Path = "energy_data.db",
    *,
    fonte: str,
    licenca: str,
    datum_override: str | None = None,
) -> dict[str, Any]:
    """Ingere dutos de etanol (.geojson/.json/.shp) no SQLite com deduplicação SHA-256."""
    if not fonte.strip() or not licenca.strip():
        raise ValueError("Os campos 'fonte' e 'licenca' são obrigatórios (Regra Zero SI).")

    path = Path(file_path)
    if not path.exists():
        raise FileNotFoundError(f"Arquivo não encontrado: {path}")

    file_hash = _sha256_file(path)
    suffix = path.suffix.lower()

    if suffix in (".geojson", ".json"):
        data = json.loads(path.read_text(encoding="utf-8"))
        features = data.get("features", [])
        datum = datum_override or "EPSG:4326 (RFC 7946)"
    elif suffix == ".shp":
        features, detected_datum = parse_shapefile_polylines(path)
        datum = datum_override or detected_datum
    else:
        raise ValueError(f"Formato não suportado: '{suffix}'. Use .geojson, .json ou .shp.")

    inseridos = 0
    ignorados_duplicados = 0
    with sqlite3.connect(str(db_path)) as conn:
        conn.executescript(SCHEMA_SQL)
        cur = conn.cursor()

        for idx, feat in enumerate(features, start=1):
            geometry = feat.get("geometry") or {}
            _validate_geojson_geometry(geometry)
            props = feat.get("properties") or {}
            geom_str = json.dumps(geometry, separators=(",", ":"), sort_keys=True)

            nome_raw = _extract_prop(props, "nome", "duto", "name", "nm_duto")
            nome = str(nome_raw).strip() if nome_raw is not None else f"SEM_NOME_#{idx}"
            operador_raw = _extract_prop(props, "operador", "operator", "empresa")
            operador = str(operador_raw).strip() if operador_raw is not None else None
            origem = _extract_prop(props, "origem", "origin")
            destino = _extract_prop(props, "destino", "destination")
            ext_fonte = _parse_float_ptbr(_extract_prop(props, "extensao", "extensao_km", "ext_km", "length_km"))
            ext_hav = geometry_length_km(geometry)
            situacao_raw = _extract_prop(props, "situacao", "status")
            situacao = str(situacao_raw).strip() if situacao_raw is not None else "A_CONFIRMAR"

            canonical = f"{nome}|{operador or ''}|{geom_str}".encode("utf-8")
            sha256_hash = hashlib.sha256(canonical).hexdigest()

            cur.execute(
                """
                INSERT OR IGNORE INTO dutos_etanol
                (nome, operador, origem, destino, extensao_fonte_km, extensao_haversine_km,
                 situacao, datum, fonte, licenca, arquivo_origem, arquivo_sha256,
                 geojson_geometry, sha256_hash)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    nome,
                    operador,
                    str(origem).strip() if origem is not None else None,
                    str(destino).strip() if destino is not None else None,
                    ext_fonte,
                    ext_hav,
                    situacao,
                    datum,
                    fonte.strip(),
                    licenca.strip(),
                    path.name,
                    file_hash,
                    geom_str,
                    sha256_hash,
                ),
            )
            if cur.rowcount > 0:
                inseridos += 1
            else:
                ignorados_duplicados += 1
        conn.commit()

    return {
        "arquivo": path.name,
        "arquivo_sha256": file_hash,
        "datum": datum,
        "lidos": len(features),
        "inseridos": inseridos,
        "duplicados_ignorados": ignorados_duplicados,
    }


def export_feature_collection(db_path: str | Path = "energy_data.db") -> dict[str, Any]:
    """Entrega FeatureCollection RFC 7946 pronta para /dutos/etanol no server.py."""
    with sqlite3.connect(str(db_path)) as conn:
        conn.row_factory = sqlite3.Row
        rows = conn.execute(
            """
            SELECT id, nome, operador, origem, destino, extensao_fonte_km,
                   extensao_haversine_km, situacao, datum, fonte, licenca,
                   arquivo_sha256, sha256_hash, geojson_geometry
            FROM dutos_etanol
            ORDER BY id ASC
            """
        ).fetchall()

    features = [
        {
            "type": "Feature",
            "properties": {
                "id": r["id"],
                "nome": r["nome"],
                "operador": r["operador"],
                "origem": r["origem"],
                "destino": r["destino"],
                "extensao_fonte_km": r["extensao_fonte_km"],
                "extensao_haversine_km": r["extensao_haversine_km"],
                "situacao": r["situacao"],
                "datum": r["datum"],
                "fonte": r["fonte"],
                "licenca": r["licenca"],
                "arquivo_sha256": r["arquivo_sha256"],
                "sha256_hash": r["sha256_hash"],
            },
            "geometry": json.loads(r["geojson_geometry"]),
        }
        for r in rows
    ]
    return {"type": "FeatureCollection", "features": features}


def nearest_dutos(lat: float, lon: float, db_path: str | Path = "energy_data.db", limit: int = 5) -> list[dict[str, Any]]:
    """Retorna os dutos mais próximos de (lat, lon) em km (cálculo real Haversine)."""
    _validate_lon_lat(lon, lat)
    fc = export_feature_collection(db_path)
    ranked: list[dict[str, Any]] = []
    for feat in fc["features"]:
        dist_km = min_distance_to_geometry_km(lat, lon, feat["geometry"])
        props = feat["properties"]
        ranked.append(
            {
                "id": props["id"],
                "nome": props["nome"],
                "operador": props["operador"],
                "distancia_km": round(dist_km, 3),
                "situacao": props["situacao"],
                "fonte": props["fonte"],
                "licenca": props["licenca"],
                "sha256_hash": props["sha256_hash"],
            }
        )
    ranked.sort(key=lambda item: item["distancia_km"])
    return ranked[: max(1, limit)]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="ETL stdlib pura para dutos de etanol (GeoJSON / SHP+DBF).")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_ing = sub.add_parser("ingest", help="Ingere arquivo .geojson ou .shp (+ .dbf/.prj) no SQLite.")
    p_ing.add_argument("file", help="Caminho para .geojson, .json ou .shp")
    p_ing.add_argument("--db", default="energy_data.db", help="Caminho do SQLite")
    p_ing.add_argument("--fonte", required=True, help="Fonte oficial/colaborativa (ex.: Webmap EPE)")
    p_ing.add_argument("--licenca", required=True, help="Licença (ex.: Dados públicos EPE / ODbL 1.0)")
    p_ing.add_argument("--datum", default=None, help="Sobrescreve rótulo de datum se confirmado")

    p_exp = sub.add_parser("export", help="Exporta FeatureCollection RFC 7946 em JSON.")
    p_exp.add_argument("--db", default="energy_data.db", help="Caminho do SQLite")

    p_dist = sub.add_parser("distance", help="Calcula distância mínima (km) de um ponto aos dutos.")
    p_dist.add_argument("--lat", type=float, required=True)
    p_dist.add_argument("--lon", type=float, required=True)
    p_dist.add_argument("--db", default="energy_data.db", help="Caminho do SQLite")
    p_dist.add_argument("--limit", type=int, default=5)

    args = parser.parse_args(argv)
    if args.cmd == "ingest":
        res = ingest_dutos(args.file, args.db, fonte=args.fonte, licenca=args.licenca, datum_override=args.datum)
        print(json.dumps(res, ensure_ascii=False, indent=2))
    elif args.cmd == "export":
        print(json.dumps(export_feature_collection(args.db), ensure_ascii=False, indent=2))
    elif args.cmd == "distance":
        print(json.dumps(nearest_dutos(args.lat, args.lon, args.db, args.limit), ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
