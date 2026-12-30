#!/usr/bin/env python3
"""Testes unitários reais (stdlib unittest) para scripts/etl_dutos_etanol.py."""

from __future__ import annotations

import json
import struct
import tempfile
import unittest
from pathlib import Path

from etl_dutos_etanol import (
    export_feature_collection,
    geometry_length_km,
    ingest_dutos,
    min_distance_to_geometry_km,
    nearest_dutos,
    parse_dbf_records,
    parse_shapefile_polylines,
)


def _build_dbf(path: Path, fields: list[tuple[str, str, int]], rows: list[tuple[bool, list[str]]]) -> None:
    """Escreve um arquivo dBASE III válido em stdlib pura."""
    header_len = 32 + 32 * len(fields) + 1
    record_len = 1 + sum(f[2] for f in fields)
    header = bytearray(32)
    header[0] = 0x03
    struct.pack_into("<IHH", header, 4, len(rows), header_len, record_len)

    descs = bytearray()
    for name, ftype, flen in fields:
        d = bytearray(32)
        encoded = name.encode("ascii")[:11]
        d[: len(encoded)] = encoded
        d[11] = ord(ftype)
        d[16] = flen
        descs.extend(d)
    descs.append(0x0D)

    body = bytearray()
    for deleted, vals in rows:
        body.append(ord("*") if deleted else ord(" "))
        for (_, _, flen), v in zip(fields, vals):
            raw = v.encode("cp1252")[:flen].ljust(flen, b" ")
            body.extend(raw)
    body.append(0x1A)

    path.write_bytes(bytes(header) + bytes(descs) + bytes(body))


def _build_shp_record(rec_num: int, shape_type: int, parts: list[list[tuple[float, float]]]) -> bytes:
    if shape_type == 0:
        content = struct.pack("<i", 0)
    else:
        all_pts = [p for part in parts for p in part]
        xs = [p[0] for p in all_pts]
        ys = [p[1] for p in all_pts]
        part_indices: list[int] = []
        cursor = 0
        for part in parts:
            part_indices.append(cursor)
            cursor += len(part)
        content = bytearray()
        content.extend(struct.pack("<i", shape_type))
        content.extend(struct.pack("<4d", min(xs), min(ys), max(xs), max(ys)))
        content.extend(struct.pack("<ii", len(parts), len(all_pts)))
        content.extend(struct.pack(f"<{len(parts)}i", *part_indices))
        for lon, lat in all_pts:
            content.extend(struct.pack("<dd", lon, lat))
        if shape_type == 13:  # PolyLineZ extra arrays
            content.extend(struct.pack("<2d", 0.0, 0.0))
            content.extend(struct.pack(f"<{len(all_pts)}d", *([0.0] * len(all_pts))))
        content = bytes(content)
    rec_header = struct.pack(">ii", rec_num, len(content) // 2)
    return rec_header + content


def _write_shp(path: Path, records: list[bytes], shape_type: int = 3) -> None:
    body = b"".join(records)
    header = bytearray(100)
    struct.pack_into(">i", header, 0, 9994)
    struct.pack_into(">i", header, 24, (100 + len(body)) // 2)
    struct.pack_into("<ii", header, 28, 1000, shape_type)
    path.write_bytes(bytes(header) + body)


class TestEtlDutosEtanol(unittest.TestCase):
    def test_shp_dbf_prj_polyline_z_null_and_deleted(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp) / "dutos"
            shp = base.with_suffix(".shp")
            dbf = base.with_suffix(".dbf")
            prj = base.with_suffix(".prj")
            db = Path(tmp) / "energy.db"

            # Ribeirão Preto -> Paulínia (approx test line) + 1 deleted + 1 null
            recs = [
                _build_shp_record(1, 13, [[(-47.810, -21.170), (-47.154, -22.761)]]),
                _build_shp_record(2, 0, []),
                _build_shp_record(3, 3, [[(-47.939, -19.747), (-47.810, -21.170)]]),
            ]
            _write_shp(shp, recs, shape_type=13)
            _build_dbf(
                dbf,
                [("NOME", "C", 25), ("OPERADOR", "C", 20), ("EXTENSAO", "C", 10)],
                [
                    (False, ["Trecho Teste RP-PA", "Operador Real", "189,4"]),
                    (False, ["Nulo", "", "0"]),
                    (True, ["Apagado", "X", "10"]),
                ],
            )
            prj.write_text('GEOGCS["GCS_SIRGAS_2000",DATUM["D_SIRGAS_2000"]]', encoding="utf-8")

            parsed_dbf = parse_dbf_records(dbf)
            self.assertEqual(len(parsed_dbf), 3)
            features, datum = parse_shapefile_polylines(shp)
            self.assertEqual(datum, "SIRGAS2000 (EPSG:4674)")
            self.assertEqual(len(features), 1)
            self.assertEqual(features[0]["properties"]["NOME"], "Trecho Teste RP-PA")

            res = ingest_dutos(shp, db, fonte="Teste Sintetico", licenca="MIT")
            self.assertEqual(res["inseridos"], 1)
            self.assertEqual(res["duplicados_ignorados"], 0)

            res2 = ingest_dutos(shp, db, fonte="Teste Sintetico", licenca="MIT")
            self.assertEqual(res2["inseridos"], 0)
            self.assertEqual(res2["duplicados_ignorados"], 1)

            fc = export_feature_collection(db)
            self.assertEqual(fc["type"], "FeatureCollection")
            self.assertNotIn("crs", fc)
            props = fc["features"][0]["properties"]
            self.assertEqual(props["extensao_fonte_km"], 189.4)
            self.assertEqual(props["situacao"], "A_CONFIRMAR")  # sem default falso "Operação"
            self.assertGreater(props["extensao_haversine_km"], 180.0)

            # Distance from exact midpoint of line should be ~0 km
            mid_lat = (-21.170 + -22.761) / 2.0
            mid_lon = (-47.810 + -47.154) / 2.0
            ranked = nearest_dutos(mid_lat, mid_lon, db)
            self.assertEqual(len(ranked), 1)
            self.assertLess(ranked[0]["distancia_km"], 0.2)

    def test_geojson_no_fake_operator_and_rejects_utm(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            gj = Path(tmp) / "sample.geojson"
            db = Path(tmp) / "energy.db"
            gj.write_text(
                json.dumps(
                    {
                        "type": "FeatureCollection",
                        "features": [
                            {
                                "type": "Feature",
                                "properties": {},
                                "geometry": {
                                    "type": "MultiLineString",
                                    "coordinates": [[[-47.0, -22.0], [-46.0, -22.0]]],
                                },
                            }
                        ],
                    }
                ),
                encoding="utf-8",
            )
            res = ingest_dutos(gj, db, fonte="GeoJSON Teste", licenca="ODbL 1.0")
            self.assertEqual(res["inseridos"], 1)
            props = export_feature_collection(db)["features"][0]["properties"]
            self.assertIsNone(props["operador"])  # proíbe inventar "Logum / Transpetro"
            self.assertEqual(props["situacao"], "A_CONFIRMAR")

            utm_shp = Path(tmp) / "utm.shp"
            _write_shp(utm_shp, [_build_shp_record(1, 3, [[(513378.0, 9591571.0), (511685.0, 9592158.0)]])])
            with self.assertRaises(ValueError):
                parse_shapefile_polylines(utm_shp)

    def test_distance_and_length_helpers(self) -> None:
        line = {"type": "LineString", "coordinates": [[-47.0, -22.0], [-47.0, -23.0]]}
        length = geometry_length_km(line)
        self.assertAlmostEqual(length, 111.195, delta=0.5)
        self.assertAlmostEqual(min_distance_to_geometry_km(-22.5, -47.0, line), 0.0, delta=0.05)


if __name__ == "__main__":
    unittest.main()
