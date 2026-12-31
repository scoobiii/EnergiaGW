#!/usr/bin/env python3
"""
Validador de esquema BDGD ANEEL / DEC-FEC e executor real de fluxo de potência (pandapower).

Regras estritas (sem mocks e sem valores default inventados):
- Nunca inventa capacidade de transformador (sn_mva), impedância (r/x), carga ou DEC/FEC.
- Valida todos os campos obrigatórios antes de chamar pandapower.
- Se 'pandapower' não estiver instalado, retorna erro explícito MISSING_PANDAPOWER (exit != 0).
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any

REQUIRED_BUS_FIELDS = ("id", "vn_kv")
REQUIRED_EXT_GRID_FIELDS = ("bus", "vm_pu")
REQUIRED_LINE_FIELDS = ("id", "from_bus", "to_bus", "length_km", "r_ohm_per_km", "x_ohm_per_km", "max_i_ka")
REQUIRED_TRAFO_FIELDS = (
    "id",
    "hv_bus",
    "lv_bus",
    "sn_mva",
    "vn_hv_kv",
    "vn_lv_kv",
    "vk_percent",
    "vkr_percent",
    "pfe_kw",
    "i0_percent",
)
REQUIRED_LOAD_FIELDS = ("id", "bus", "p_mw", "q_mvar")
REQUIRED_DEC_FEC_FIELDS = ("conjunto", "ano", "dec_horas", "fec_vezes", "fonte_oficial")


class BdgdValidationError(ValueError):
    def __init__(self, code: str, message: str) -> None:
        super().__init__(message)
        self.code = code


def _require_positive_number(obj: dict[str, Any], field: str, ctx: str) -> float:
    val = obj.get(field)
    if not isinstance(val, (int, float)) or isinstance(val, bool) or val <= 0:
        raise BdgdValidationError("INVALID_VALUE", f"{ctx}.{field} deve ser número > 0 (recebido: {val!r}).")
    return float(val)


def _require_number(obj: dict[str, Any], field: str, ctx: str) -> float:
    val = obj.get(field)
    if not isinstance(val, (int, float)) or isinstance(val, bool):
        raise BdgdValidationError("INVALID_VALUE", f"{ctx}.{field} deve ser número (recebido: {val!r}).")
    return float(val)


def _require_fields(obj: dict[str, Any], fields: tuple[str, ...], ctx: str) -> None:
    missing = [f for f in fields if f not in obj or obj[f] is None]
    if missing:
        raise BdgdValidationError("MISSING_REQUIRED_FIELD", f"{ctx} sem campo(s) obrigatório(s): {', '.join(missing)}.")


def validate_bdgd_network(data: dict[str, Any]) -> dict[str, int]:
    """Valida estritamente o payload elétrico BDGD ANEEL antes do solver pandapower."""
    if not isinstance(data, dict):
        raise BdgdValidationError("INVALID_SCHEMA", "Raiz do JSON deve ser um objeto.")
    if not data.get("source"):
        raise BdgdValidationError("MISSING_REQUIRED_FIELD", "Campo 'source' (proveniência oficial BDGD) é obrigatório.")

    for section in ("buses", "ext_grids", "lines", "transformers", "loads"):
        if not isinstance(data.get(section), list):
            raise BdgdValidationError("MISSING_REQUIRED_FIELD", f"Lista '{section}' ausente ou inválida.")

    if len(data["buses"]) == 0:
        raise BdgdValidationError("INVALID_VALUE", "'buses' não pode estar vazio.")
    if len(data["ext_grids"]) == 0:
        raise BdgdValidationError("INVALID_VALUE", "'ext_grids' (barra slack) não pode estar vazio.")

    bus_ids: set[Any] = set()
    for i, b in enumerate(data["buses"]):
        ctx = f"buses[{i}]"
        _require_fields(b, REQUIRED_BUS_FIELDS, ctx)
        _require_positive_number(b, "vn_kv", ctx)
        bus_ids.add(b["id"])

    for i, g in enumerate(data["ext_grids"]):
        ctx = f"ext_grids[{i}]"
        _require_fields(g, REQUIRED_EXT_GRID_FIELDS, ctx)
        if g["bus"] not in bus_ids:
            raise BdgdValidationError("INVALID_REFERENCE", f"{ctx}.bus '{g['bus']}' não existe em buses.")
        _require_positive_number(g, "vm_pu", ctx)

    for i, ln in enumerate(data["lines"]):
        ctx = f"lines[{i}]"
        _require_fields(ln, REQUIRED_LINE_FIELDS, ctx)
        if ln["from_bus"] not in bus_ids or ln["to_bus"] not in bus_ids:
            raise BdgdValidationError("INVALID_REFERENCE", f"{ctx} referencia barra inexistente.")
        _require_positive_number(ln, "length_km", ctx)
        _require_number(ln, "r_ohm_per_km", ctx)
        _require_number(ln, "x_ohm_per_km", ctx)
        _require_positive_number(ln, "max_i_ka", ctx)

    for i, tr in enumerate(data["transformers"]):
        ctx = f"transformers[{i}]"
        _require_fields(tr, REQUIRED_TRAFO_FIELDS, ctx)
        if tr["hv_bus"] not in bus_ids or tr["lv_bus"] not in bus_ids:
            raise BdgdValidationError("INVALID_REFERENCE", f"{ctx} referencia barra inexistente.")
        _require_positive_number(tr, "sn_mva", ctx)
        _require_positive_number(tr, "vn_hv_kv", ctx)
        _require_positive_number(tr, "vn_lv_kv", ctx)
        _require_positive_number(tr, "vk_percent", ctx)
        _require_number(tr, "vkr_percent", ctx)
        _require_number(tr, "pfe_kw", ctx)
        _require_number(tr, "i0_percent", ctx)

    for i, ld in enumerate(data["loads"]):
        ctx = f"loads[{i}]"
        _require_fields(ld, REQUIRED_LOAD_FIELDS, ctx)
        if ld["bus"] not in bus_ids:
            raise BdgdValidationError("INVALID_REFERENCE", f"{ctx}.bus '{ld['bus']}' não existe em buses.")
        _require_number(ld, "p_mw", ctx)
        _require_number(ld, "q_mvar", ctx)

    return {
        "buses": len(data["buses"]),
        "ext_grids": len(data["ext_grids"]),
        "lines": len(data["lines"]),
        "transformers": len(data["transformers"]),
        "loads": len(data["loads"]),
    }


def validate_dec_fec_records(records: Any) -> int:
    if not isinstance(records, list) or len(records) == 0:
        raise BdgdValidationError("INVALID_VALUE", "DEC/FEC deve ser uma lista não vazia.")
    for i, rec in enumerate(records):
        ctx = f"dec_fec[{i}]"
        if not isinstance(rec, dict):
            raise BdgdValidationError("INVALID_SCHEMA", f"{ctx} deve ser um objeto.")
        _require_fields(rec, REQUIRED_DEC_FEC_FIELDS, ctx)
        dec = _require_number(rec, "dec_horas", ctx)
        fec = _require_number(rec, "fec_vezes", ctx)
        if dec < 0 or fec < 0:
            raise BdgdValidationError("INVALID_VALUE", f"{ctx} não aceita DEC/FEC negativo.")
    return len(records)


def run_pandapower(data: dict[str, Any]) -> dict[str, Any]:
    """Executa fluxo de potência AC real com pandapower (nunca simula fallback)."""
    try:
        import pandapower as pp  # type: ignore[import-not-found]
    except ImportError as exc:
        raise BdgdValidationError(
            "MISSING_PANDAPOWER",
            "Solver 'pandapower' não está instalado. Instale com: pip install pandapower",
        ) from exc

    net = pp.create_empty_network(name=str(data["source"]))
    bus_map: dict[Any, int] = {}
    for b in data["buses"]:
        bus_map[b["id"]] = int(pp.create_bus(net, vn_kv=float(b["vn_kv"]), name=str(b["id"])))

    for g in data["ext_grids"]:
        pp.create_ext_grid(net, bus=bus_map[g["bus"]], vm_pu=float(g["vm_pu"]))

    for ln in data["lines"]:
        pp.create_line_from_parameters(
            net,
            from_bus=bus_map[ln["from_bus"]],
            to_bus=bus_map[ln["to_bus"]],
            length_km=float(ln["length_km"]),
            r_ohm_per_km=float(ln["r_ohm_per_km"]),
            x_ohm_per_km=float(ln["x_ohm_per_km"]),
            c_nf_per_km=float(ln.get("c_nf_per_km", 0.0)),
            max_i_ka=float(ln["max_i_ka"]),
            name=str(ln["id"]),
        )

    for tr in data["transformers"]:
        pp.create_transformer_from_parameters(
            net,
            hv_bus=bus_map[tr["hv_bus"]],
            lv_bus=bus_map[tr["lv_bus"]],
            sn_mva=float(tr["sn_mva"]),
            vn_hv_kv=float(tr["vn_hv_kv"]),
            vn_lv_kv=float(tr["vn_lv_kv"]),
            vk_percent=float(tr["vk_percent"]),
            vkr_percent=float(tr["vkr_percent"]),
            pfe_kw=float(tr["pfe_kw"]),
            i0_percent=float(tr["i0_percent"]),
            name=str(tr["id"]),
        )

    for ld in data["loads"]:
        pp.create_load(net, bus=bus_map[ld["bus"]], p_mw=float(ld["p_mw"]), q_mvar=float(ld["q_mvar"]), name=str(ld["id"]))

    pp.runpp(net)

    bus_results = [
        {"id": str(net.bus.loc[idx, "name"]), "vm_pu": round(float(row["vm_pu"]), 4)}
        for idx, row in net.res_bus.iterrows()
    ]
    line_results = [
        {"id": str(net.line.loc[idx, "name"]), "loading_pct": round(float(row["loading_percent"]), 2)}
        for idx, row in net.res_line.iterrows()
    ]
    trafo_results = [
        {"id": str(net.trafo.loc[idx, "name"]), "loading_pct": round(float(row["loading_percent"]), 2)}
        for idx, row in net.res_trafo.iterrows()
    ]
    overloaded = [x for x in line_results + trafo_results if x["loading_pct"] >= 100.0]
    warnings = [x for x in line_results + trafo_results if 80.0 <= x["loading_pct"] < 100.0]
    return {
        "status": "ok",
        "solver": "pandapower.runpp",
        "source": data["source"],
        "bus_voltages_pu": bus_results,
        "line_loading_pct": line_results,
        "trafo_loading_pct": trafo_results,
        "warning_elements": warnings,
        "overloaded_elements": overloaded,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Valida BDGD ANEEL/DEC-FEC e executa pandapower (sem mocks).")
    parser.add_argument("--input", required=True, help="Caminho para JSON BDGD validado.")
    parser.add_argument("--dec-fec", default=None, help="Caminho opcional para JSON DEC/FEC oficial.")
    parser.add_argument("--validate-only", action="store_true", help="Valida esquema sem rodar solver.")
    args = parser.parse_args(argv)

    input_path = Path(args.input)
    if not input_path.exists():
        print(json.dumps({"status": "error", "code": "MISSING_INPUT_FILE", "message": str(input_path)}))
        return 1

    try:
        data = json.loads(input_path.read_text(encoding="utf-8"))
        counts = validate_bdgd_network(data)
        dec_count = None
        if args.dec_fec:
            dec_path = Path(args.dec_fec)
            if not dec_path.exists():
                raise BdgdValidationError("MISSING_INPUT_FILE", f"Arquivo DEC/FEC ausente: {dec_path}")
            dec_count = validate_dec_fec_records(json.loads(dec_path.read_text(encoding="utf-8")))

        if args.validate_only:
            print(json.dumps({"status": "valid", "counts": counts, "dec_fec_records": dec_count}, ensure_ascii=False))
            return 0

        report = run_pandapower(data)
        report["dec_fec_records"] = dec_count
        print(json.dumps(report, ensure_ascii=False, indent=2))
        return 0
    except BdgdValidationError as exc:
        print(json.dumps({"status": "error", "code": exc.code, "message": str(exc)}, ensure_ascii=False))
        return 1
    except json.JSONDecodeError as exc:
        print(json.dumps({"status": "error", "code": "INVALID_JSON", "message": str(exc)}, ensure_ascii=False))
        return 1


if __name__ == "__main__":
    sys.exit(main())
