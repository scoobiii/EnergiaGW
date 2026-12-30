#!/usr/bin/env python3
"""Testes unitários reais (stdlib unittest) para scripts/etl_dutos_etanol.py."""

from __future__ import annotations

import csv
import io
import json
import struct
import tempfile
import unittest
from pathlib import Path

from etl_dutos_etanol import (
    convert_file,
    export_csv,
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


def _build_shp_record(
    rec_num: int,
    shape_type: int,
    parts: list[list[tuple[float, float]]],
    *,
    z_values: list[float] | None = None,
    m_values: list[float] | None = None,
) -> bytes:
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
        buf = bytearray()
        buf.extend(struct.pack("<i", shape_type))
        buf.extend(struct.pack("<4d", min(xs), min(ys), max(xs), max(ys)))
        buf.extend(struct.pack("<ii", len(parts), len(all_pts)))
        buf.extend(struct.pack(f"<{len(parts)}i", *part_indices))
        for lon, lat in all_pts:
            buf.extend(struct.pack("<dd", lon, lat))
        if shape_type == 13:
            zs = z_values if z_values is not None else [0.0] * len(all_pts)
            buf.extend(struct.pack("<2d", min(zs), max(zs)))
            buf.extend(struct.pack(f"<{len(zs)}d", *zs))
            if m_values is not None:
                buf.extend(struct.pack("<2d", min(m_values), max(m_values)))
                buf.extend(struct.pack(f"<{len(m_values)}d", *m_values))
        elif shape_type == 23 and m_values is not None:
            buf.extend(struct.pack("<2d", min(m_values), max(m_values)))
            buf.extend(struct.pack(f"<{len(m_values)}d", *m_values))
        content = bytes(buf)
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
    def test_polyline_z_m_dbf_diametro_csv_and_geojson_export(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp) / "dutos"
            shp = base.with_suffix(".shp")
            dbf = base.with_suffix(".dbf")
            prj = base.with_suffix(".prj")
            db = Path(tmp) / "energy.db"
            out_geojson = Path(tmp) / "out.geojson"
            out_csv = Path(tmp) / "out.csv"

            # PolyLineZ (com Z e M reais) + PolyLineM (com nodata ESRI) + Null + Deleted
            recs = [
                _build_shp_record(
                    1,
                    13,
                    [[(-47.810, -21.170), (-47.154, -22.761)]],
                    z_values=[540.5, 592.25],
                    m_values=[0.0, 189.4],
                ),
                _build_shp_record(
                    2,
                    23,
                    [[(-47.939, -19.747), (-47.810, -21.170)]],
                    m_values=[-1.0e39, 143.2],
                ),
                _build_shp_record(3, 0, []),
                _build_shp_record(4, 3, [[(-46.5, -23.4), (-46.0, -23.4)]]),
            ]
            _write_shp(shp, recs, shape_type=13)
            _build_dbf(
                dbf,
                [
                    ("NOME", "C", 25),
                    ("OPERADOR", "C", 20),
                    ("DIAMETRO", "C", 10),
                    ("EXTENSAO", "C", 10),
                ],
                [
                    (False, ["Trecho Teste RP-PA", "Operador Real", "20 pol", "189,4"]),
                    (False, ["Trecho Teste UB-RP", "Operador Real", "20 pol", "143,2"]),
                    (False, ["Nulo", "", "", "0"]),
                    (True, ["Apagado", "X", "8 pol", "10"]),
                ],
            )
            prj.write_text('GEOGCS["GCS_SIRGAS_2000",DATUM["D_SIRGAS_2000"]]', encoding="utf-8")

            self.assertEqual(len(parse_dbf_records(dbf)), 4)
            features, datum = parse_shapefile_polylines(shp)
            self.assertEqual(datum, "SIRGAS2000 (EPSG:4674)")
            self.assertEqual(len(features), 2)

            # PolyLineZ preserva coordenadas 3D [lon, lat, z] e medidas M reais
            f0 = features[0]
            self.assertEqual(f0["geometry"]["coordinates"][0], [-47.81, -21.17, 540.5])
            self.assertEqual(f0["geometry"]["coordinates"][1], [-47.154, -22.761, 592.25])
            self.assertTrue(f0["properties"]["_has_z"])
            self.assertEqual(f0["properties"]["_z_min"], 540.5)
            self.assertEqual(f0["properties"]["_z_max"], 592.25)
            self.assertTrue(f0["properties"]["_has_m"])
            self.assertEqual(f0["properties"]["_m_values"], [0.0, 189.4])

            # PolyLineM ignora ESRI nodata (-1e39 -> None) mantendo M válido (143.2)
            f1 = features[1]
            self.assertFalse(f1["properties"]["_has_z"])
            self.assertTrue(f1["properties"]["_has_m"])
            self.assertEqual(f1["properties"]["_m_values"], [None, 143.2])
            self.assertEqual(f1["properties"]["_m_min"], 143.2)
            self.assertEqual(f1["properties"]["_m_max"], 143.2)

            # Ingestão + deduplicação SHA-256
            res = ingest_dutos(shp, db, fonte="Teste Sintetico", licenca="MIT")
            self.assertEqual(res["inseridos"], 2)
            res2 = ingest_dutos(shp, db, fonte="Teste Sintetico", licenca="MIT")
            self.assertEqual(res2["inseridos"], 0)
            self.assertEqual(res2["duplicados_ignorados"], 2)

            # GeoJSON export preserva diametro, Z, M e atributos DBF completos
            fc = export_feature_collection(db)
            self.assertNotIn("crs", fc)
            p0 = fc["features"][0]["properties"]
            self.assertEqual(p0["diametro"], "20 pol")
            self.assertEqual(p0["extensao_fonte_km"], 189.4)
            self.assertEqual(p0["situacao"], "A_CONFIRMAR")
            self.assertTrue(p0["has_z"])
            self.assertEqual(p0["z_max"], 592.25)
            self.assertEqual(p0["atributos_dbf"]["DIAMETRO"], "20 pol")
            self.assertEqual(p0["atributos_dbf"]["m_values"], [0.0, 189.4])

            # CSV export a partir do SQLite
            csv_text = export_csv(db)
            rows = list(csv.DictReader(io.StringIO(csv_text)))
            self.assertEqual(len(rows), 2)
            self.assertEqual(rows[0]["diametro"], "20 pol")
            self.assertEqual(rows[0]["z_min"], "540.5")
            self.assertEqual(rows[1]["m_min"], "143.2")

            # Conversão direta SHP -> GeoJSON e SHP -> CSV sem SQLite
            c_gj = convert_file(shp, out_geojson, fonte="Teste Direto", licenca="MIT")
            self.assertEqual(c_gj["exportados"], 2)
            self.assertEqual(json.loads(out_geojson.read_text(encoding="utf-8"))["type"], "FeatureCollection")

            c_csv = convert_file(shp, out_csv, fonte="Teste Direto", licenca="MIT", delimiter=";")
            self.assertEqual(c_csv["formato"], "csv")
            csv_rows = list(csv.DictReader(io.StringIO(out_csv.read_text(encoding="utf-8")), delimiter=";"))
            self.assertEqual(len(csv_rows), 2)
            self.assertEqual(csv_rows[0]["operador"], "Operador Real")

            # Distância real Haversine no ponto médio do primeiro duto
            ranked = nearest_dutos((-21.170 + -22.761) / 2.0, (-47.810 + -47.154) / 2.0, db)
            self.assertEqual(ranked[0]["diametro"], "20 pol")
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
                                    "coordinates": [[[-47.0, -22.0, 610.0], [-46.0, -22.0, 625.0]]],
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
            self.assertIsNone(props["operador"])
            self.assertIsNone(props["diametro"])
            self.assertEqual(props["situacao"], "A_CONFIRMAR")
            self.assertTrue(props["has_z"])
            self.assertEqual(props["z_min"], 610.0)

            utm_shp = Path(tmp) / "utm.shp"
            _write_shp(utm_shp, [_build_shp_record(1, 3, [[(513378.0, 9591571.0), (511685.0, 9592158.0)]])])
            with self.assertRaises(ValueError):
                parse_shapefile_polylines(utm_shp)

    def test_distance_and_length_helpers(self) -> None:
        line = {"type": "LineString", "coordinates": [[-47.0, -22.0], [-47.0, -23.0]]}
        self.assertAlmostEqual(geometry_length_km(line), 111.195, delta=0.5)
        self.assertAlmostEqual(min_distance_to_geometry_km(-22.5, -47.0, line), 0.0, delta=0.05)


if __name__ == "__main__":
    unittest.main()
