"""Testes unitários stdlib para scripts/build_snapshot.py e scripts/power_flow_bdgd.py."""

from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path

from build_snapshot import (
    MANIFEST_SCHEMA,
    build_manifest,
    overpass_to_geojson,
    sha256_bytes,
    verify_manifest,
    write_artifact_file,
)
from power_flow_bdgd import (
    BdgdValidationError,
    main as bdgd_main,
    run_pandapower,
    validate_bdgd_network,
    validate_dec_fec_records,
)


def _sample_valid_bdgd() -> dict:
    """Fixture sintética exclusivamente para testar o validador de esquema."""
    return {
        "source": "FIXTURE_SCHEMA_TEST_ONLY",
        "buses": [
            {"id": "B1", "vn_kv": 138.0},
            {"id": "B2", "vn_kv": 13.8},
        ],
        "ext_grids": [{"bus": "B1", "vm_pu": 1.0}],
        "lines": [
            {
                "id": "L1",
                "from_bus": "B1",
                "to_bus": "B1",
                "length_km": 1.0,
                "r_ohm_per_km": 0.1,
                "x_ohm_per_km": 0.4,
                "max_i_ka": 0.5,
            }
        ],
        "transformers": [
            {
                "id": "T1",
                "hv_bus": "B1",
                "lv_bus": "B2",
                "sn_mva": 25.0,
                "vn_hv_kv": 138.0,
                "vn_lv_kv": 13.8,
                "vk_percent": 10.0,
                "vkr_percent": 0.5,
                "pfe_kw": 20.0,
                "i0_percent": 0.3,
            }
        ],
        "loads": [{"id": "LD1", "bus": "B2", "p_mw": 10.0, "q_mvar": 3.0}],
    }


class TestBuildSnapshot(unittest.TestCase):
    def test_overpass_to_geojson_rfc7946_and_manifest_verification(self) -> None:
        raw_overpass = {
            "remark": None,
            "elements": [
                {"type": "node", "id": 1, "lat": -22.76, "lon": -47.15, "tags": {"name": "Nó Teste"}},
                {
                    "type": "way",
                    "id": 2,
                    "tags": {"operator": "Operador Teste", "substance": "ethanol"},
                    "geometry": [{"lat": -22.76, "lon": -47.15}, {"lat": -21.17, "lon": -47.81}],
                },
                {"type": "way", "id": 3, "tags": {}, "geometry": [{"lat": -22.0, "lon": -47.0}]},
            ],
        }
        gj = overpass_to_geojson(raw_overpass, "overpass_etanolduto", "2026-12-31T06:00:00Z")
        self.assertEqual(gj["type"], "FeatureCollection")
        self.assertNotIn("crs", gj)
        self.assertEqual(len(gj["features"]), 2)
        self.assertEqual(gj["metadata"]["verification_status"], "UNVERIFIED")
        self.assertEqual(gj["metadata"]["license"], "ODbL 1.0")

        with tempfile.TemporaryDirectory() as tmp:
            out_dir = Path(tmp)
            raw_bytes, digest = write_artifact_file(out_dir, "infra.geojson", gj)
            self.assertEqual(digest, sha256_bytes(raw_bytes))
            manifest = build_manifest(
                [
                    {
                        "name": "overpass_etanolduto",
                        "file": "infra.geojson",
                        "status": "ok",
                        "record_count": 2,
                        "bytes": len(raw_bytes),
                        "sha256": digest,
                    }
                ],
                "2026-12-31T06:00:00Z",
            )
            self.assertEqual(manifest["schema"], MANIFEST_SCHEMA)
            self.assertEqual(manifest["ok_count"], 1)
            write_artifact_file(out_dir, "manifest.json", manifest)

            ok, errs = verify_manifest(out_dir)
            self.assertTrue(ok)
            self.assertEqual(errs, [])

            # Tamper file -> must detect SHA-256 mismatch
            (out_dir / "infra.geojson").write_text('{"tampered":true}\n', encoding="utf-8")
            ok_tampered, errs_tampered = verify_manifest(out_dir)
            self.assertFalse(ok_tampered)
            self.assertTrue(any("SHA-256" in e for e in errs_tampered))


class TestPowerFlowBdgd(unittest.TestCase):
    def test_validate_bdgd_accepts_complete_and_rejects_missing_or_invalid(self) -> None:
        counts = validate_bdgd_network(_sample_valid_bdgd())
        self.assertEqual(counts["transformers"], 1)

        missing_source = _sample_valid_bdgd()
        del missing_source["source"]
        with self.assertRaises(BdgdValidationError) as ctx:
            validate_bdgd_network(missing_source)
        self.assertEqual(ctx.exception.code, "MISSING_REQUIRED_FIELD")

        missing_mva = _sample_valid_bdgd()
        del missing_mva["transformers"][0]["sn_mva"]
        with self.assertRaises(BdgdValidationError) as ctx:
            validate_bdgd_network(missing_mva)
        self.assertEqual(ctx.exception.code, "MISSING_REQUIRED_FIELD")

        bad_ref = _sample_valid_bdgd()
        bad_ref["loads"][0]["bus"] = "INEXISTENTE"
        with self.assertRaises(BdgdValidationError) as ctx:
            validate_bdgd_network(bad_ref)
        self.assertEqual(ctx.exception.code, "INVALID_REFERENCE")

        neg_dec = [{"conjunto": "SP-TESTE", "ano": 2025, "dec_horas": -1.0, "fec_vezes": 2.0, "fonte_oficial": "ANEEL"}]
        with self.assertRaises(BdgdValidationError):
            validate_dec_fec_records(neg_dec)

        valid_dec = [{"conjunto": "SP-TESTE", "ano": 2025, "dec_horas": 5.2, "fec_vezes": 2.1, "fonte_oficial": "ANEEL"}]
        self.assertEqual(validate_dec_fec_records(valid_dec), 1)

    def test_cli_validate_only_and_missing_file_or_solver(self) -> None:
        self.assertEqual(bdgd_main(["--input", "/nao/existe.json"]), 1)

        with tempfile.TemporaryDirectory() as tmp:
            p = Path(tmp) / "bdgd.json"
            p.write_text(json.dumps(_sample_valid_bdgd()), encoding="utf-8")
            self.assertEqual(bdgd_main(["--input", str(p), "--validate-only"]), 0)

            try:
                import pandapower  # noqa: F401
            except ImportError:
                with self.assertRaises(BdgdValidationError) as ctx:
                    run_pandapower(_sample_valid_bdgd())
                self.assertEqual(ctx.exception.code, "MISSING_PANDAPOWER")
