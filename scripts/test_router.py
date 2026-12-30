#!/usr/bin/env python3
"""
Roteador determinístico de testes e auditoria SI do repositório EnergiaGW (Matriz BR).

Mapeia arquivos alterados (git diff) ou suítes explícitas para os comandos Gradle/JaCoCo
reais do projeto — sem mocks, sem dependências externas e sem alterar o limiar 1.00.
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Sequence

REPO_ROOT = Path(__file__).resolve().parent.parent
GRADLEW = "./gradlew"
JACOCO_XML = REPO_ROOT / "app/build/reports/jacoco/jacocoCoreCoverageReport/jacocoCoreCoverageReport.xml"
TEST_RESULTS_DIR = REPO_ROOT / "app/build/test-results/testDebugUnitTest"


@dataclass(frozen=True)
class RouteRule:
    suite: str
    description: str
    path_patterns: tuple[str, ...]
    tests: tuple[str, ...]
    tasks: tuple[str, ...]


ROUTES: tuple[RouteRule, ...] = (
    RouteRule(
        suite="harness",
        description="Roteador determinístico, validador JSON estrito, conhecimento e cliente Qwen local",
        path_patterns=(
            r"^app/src/main/java/com/example/harness/validation/",
            r"^app/src/main/java/com/example/harness/remote/",
            r"^app/src/main/java/com/example/harness/data/HarnessKnowledgeBase\.kt$",
            r"^app/src/main/java/com/example/harness/model/",
            r"^app/src/test/java/com/example/(HarnessIntentValidatorTest|HarnessFullCoverageTest|QwenLocalClientTest)\.kt$",
        ),
        tests=(
            "com.example.HarnessIntentValidatorTest",
            "com.example.HarnessFullCoverageTest",
            "com.example.QwenLocalClientTest",
        ),
        tasks=(":app:testDebugUnitTest",),
    ),
    RouteRule(
        suite="global_warm",
        description="Simulador conceitual ISO Global Warm 45 °C e exportador JSON SHA-256",
        path_patterns=(
            r"^app/src/main/java/com/example/harness/data/GlobalWarmEngine\.kt$",
            r"^app/src/main/java/com/example/harness/ui/GlobalWarmSheet\.kt$",
            r"^app/src/test/java/com/example/GlobalWarmAndReceiptTest\.kt$",
        ),
        tests=("com.example.GlobalWarmAndReceiptTest",),
        tasks=(":app:testDebugUnitTest",),
    ),
    RouteRule(
        suite="geo",
        description="Catálogo energy-data-br, GeoJSON, Overpass HTTP e repositório Room",
        path_patterns=(
            r"^app/src/main/java/com/example/energy_data_br/",
            r"^app/src/test/java/com/example/(GeoJsonToolsEdgeTest|OverpassAndRepositoryTest|MatrizBrUnitTest)\.kt$",
        ),
        tests=(
            "com.example.GeoJsonToolsEdgeTest",
            "com.example.OverpassAndRepositoryTest",
            "com.example.MatrizBrUnitTest",
        ),
        tasks=(":app:testDebugUnitTest",),
    ),
    RouteRule(
        suite="ui",
        description="Smoke tests Robolectric de UI Compose e navegação principal",
        path_patterns=(
            r"^app/src/main/java/com/example/MainActivity\.kt$",
            r"^app/src/main/java/com/example/dashboard/",
            r"^app/src/main/java/com/example/harness/ui/HarnessAssistantSheet\.kt$",
            r"^app/src/test/java/com/example/(MatrizBrRobolectricTest|ExampleRobolectricTest)\.kt$",
        ),
        tests=(
            "com.example.MatrizBrRobolectricTest",
            "com.example.ExampleRobolectricTest",
        ),
        tasks=(":app:testDebugUnitTest",),
    ),
    RouteRule(
        suite="coverage",
        description="Suíte completa + relatório XML/HTML/CSV + gate JaCoCo 100% linhas do núcleo",
        path_patterns=(
            r"^app/build\.gradle\.kts$",
            r"^\.github/workflows/build-apk\.yml$",
        ),
        tests=(),
        tasks=(
            ":app:testDebugUnitTest",
            ":app:jacocoCoreCoverageReport",
            ":app:jacocoCoreCoverageVerify",
        ),
    ),
    RouteRule(
        suite="build",
        description="Compilação completa do APK Debug (após testes)",
        path_patterns=(),
        tests=(),
        tasks=(":app:assembleDebug",),
    ),
)

SUITE_MAP: dict[str, RouteRule] = {rule.suite: rule for rule in ROUTES}


@dataclass(frozen=True)
class SiCheckResult:
    rule_id: str
    status: str  # PASS | WARN | FAIL
    detail: str


def run_si_checks(root: Path = REPO_ROOT) -> list[SiCheckResult]:
    """Audita estaticamente o repositório contra regras verificáveis do ENERGIAGW_SI_v1.0.0.md."""
    results: list[SiCheckResult] = []

    si_doc = root / "docs/ENERGIAGW_SI_v1.0.0.md"
    results.append(
        SiCheckResult(
            "SI-DOC",
            "PASS" if si_doc.exists() else "FAIL",
            "docs/ENERGIAGW_SI_v1.0.0.md presente." if si_doc.exists() else "docs/ENERGIAGW_SI_v1.0.0.md ausente.",
        )
    )

    gradle_file = root / "app/build.gradle.kts"
    if gradle_file.exists():
        text = gradle_file.read_text(encoding="utf-8")
        has_gate = 'minimum = "1.00".toBigDecimal()' in text and "jacocoCoreCoverageVerify" in text
        results.append(
            SiCheckResult(
                "SI-7-JACOCO",
                "PASS" if has_gate else "FAIL",
                "Gate JaCoCo LINE minimum=1.00 intacto em app/build.gradle.kts."
                if has_gate
                else "Gate JaCoCo minimum=1.00 ausente ou reduzido!",
            )
        )
    else:
        results.append(SiCheckResult("SI-7-JACOCO", "FAIL", "app/build.gradle.kts não encontrado."))

    gw_engine = root / "app/src/main/java/com/example/harness/data/GlobalWarmEngine.kt"
    if gw_engine.exists():
        text = gw_engine.read_text(encoding="utf-8")
        honest_sig = "sem assinatura Ed25519" in text
        results.append(
            SiCheckResult(
                "SI-6-HASH",
                "PASS" if honest_sig else "FAIL",
                "AuditReceiptExporter rotula integridade como SHA-256 local sem Ed25519 falso."
                if honest_sig
                else "AuditReceiptExporter sem ressalva honesta de ausência de assinatura Ed25519.",
            )
        )
    else:
        results.append(SiCheckResult("SI-6-HASH", "FAIL", "GlobalWarmEngine.kt não encontrado."))

    router_kt = root / "app/src/main/java/com/example/harness/validation/HarnessDeterministicRouter.kt"
    results.append(
        SiCheckResult(
            "SI-5-ROUTER",
            "PASS" if router_kt.exists() else "FAIL",
            "HarnessDeterministicRouter.kt presente." if router_kt.exists() else "HarnessDeterministicRouter.kt ausente.",
        )
    )

    catalog = root / "app/src/main/java/com/example/energy_data_br/data/EnergyCatalog.kt"
    if catalog.exists():
        text = catalog.read_text(encoding="utf-8")
        if "BEN 2026" in text and "86,8%" in text:
            results.append(SiCheckResult("SI-3-BEN", "PASS", "EnergyCatalog.kt atualizado para EPE BEN 2026 (base 2025)."))
        else:
            results.append(
                SiCheckResult(
                    "SI-3-BEN",
                    "WARN",
                    "Dívida conhecida: EnergyCatalog.kt ainda referencia BEN 2025 (ano-base 2024) — migrar para BEN 2026 (86,8%).",
                )
            )
    else:
        results.append(SiCheckResult("SI-3-BEN", "FAIL", "EnergyCatalog.kt não encontrado."))

    workflow = root / ".github/workflows/build-apk.yml"
    if workflow.exists():
        text = workflow.read_text(encoding="utf-8")
        if "keytool -genkeypair" in text and "debug.keystore" in text:
            results.append(
                SiCheckResult(
                    "SI-6-KEYSTORE",
                    "WARN",
                    "Dívida conhecida: build-apk.yml gera debug.keystore efêmera se ausente (impede atualização entre builds).",
                )
            )
        else:
            results.append(SiCheckResult("SI-6-KEYSTORE", "PASS", "Workflow não gera keystore efêmera."))
    else:
        results.append(SiCheckResult("SI-6-KEYSTORE", "WARN", ".github/workflows/build-apk.yml não encontrado."))

    return results


def detect_changed_files() -> list[str]:
    cmd = ["git", "status", "--porcelain"]
    proc = subprocess.run(cmd, cwd=REPO_ROOT, capture_output=True, text=True, check=False)
    if proc.returncode != 0:
        return []
    files: list[str] = []
    for line in proc.stdout.splitlines():
        if len(line) >= 4:
            path_part = line[3:].strip()
            if " -> " in path_part:
                path_part = path_part.split(" -> ", 1)[1].strip()
            files.append(path_part)
    return files


def route_files(files: Sequence[str]) -> tuple[list[str], list[str], list[str]]:
    """Retorna (suítes selecionadas, comandos de teste únicos, tasks Gradle)."""
    if not files:
        return ["coverage"], [], list(SUITE_MAP["coverage"].tasks)

    matched_suites: list[str] = []
    tests: list[str] = []
    tasks: list[str] = []

    for rule in ROUTES:
        if any(re.search(pat, f) for f in files for pat in rule.path_patterns):
            matched_suites.append(rule.suite)
            for t in rule.tests:
                if t not in tests:
                    tests.append(t)
            for task in rule.tasks:
                if task not in tasks:
                    tasks.append(task)

    if not matched_suites:
        return ["coverage"], [], list(SUITE_MAP["coverage"].tasks)

    if "coverage" in matched_suites:
        return matched_suites, [], list(SUITE_MAP["coverage"].tasks)

    return matched_suites, tests, tasks


def build_gradle_command(tasks: Sequence[str], tests: Sequence[str]) -> list[str]:
    cmd = [GRADLEW, *tasks]
    for test_cls in tests:
        cmd.extend(["--tests", test_cls])
    cmd.append("--no-daemon")
    return cmd


def summarize_reports() -> dict[str, object]:
    summary: dict[str, object] = {}
    if TEST_RESULTS_DIR.exists():
        total = failures = errors = 0
        for xml_file in sorted(TEST_RESULTS_DIR.glob("TEST-*.xml")):
            root = ET.parse(xml_file).getroot()
            total += int(root.attrib.get("tests", 0))
            failures += int(root.attrib.get("failures", 0))
            errors += int(root.attrib.get("errors", 0))
        summary["tests"] = {"total": total, "failures": failures, "errors": errors}
    if JACOCO_XML.exists():
        root = ET.parse(JACOCO_XML).getroot()
        counters: dict[str, dict[str, float | int]] = {}
        for c in root.findall("counter"):
            cov = int(c.attrib["covered"])
            mis = int(c.attrib["missed"])
            tot = cov + mis
            pct = round((100.0 * cov / tot), 2) if tot else 0.0
            counters[c.attrib["type"]] = {"covered": cov, "total": tot, "pct": pct}
        summary["jacoco"] = counters
    return summary


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Roteador determinístico de testes e verificação SI do EnergiaGW."
    )
    parser.add_argument(
        "--suite",
        choices=("auto", "si", "harness", "global_warm", "geo", "ui", "coverage", "build", "all"),
        default="auto",
        help="Suíte alvo (padrão: auto via git status).",
    )
    parser.add_argument(
        "--files",
        nargs="*",
        default=None,
        help="Lista explícita de caminhos alterados para roteamento (sobrescreve git status).",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Apenas mostra os comandos planejados sem executar Gradle.",
    )
    parser.add_argument(
        "--json",
        action="store_true",
        help="Saída em JSON estruturado.",
    )
    args = parser.parse_args(argv)

    if args.suite == "si":
        checks = run_si_checks()
        failed = any(c.status == "FAIL" for c in checks)
        if args.json:
            print(json.dumps({"suite": "si", "ok": not failed, "checks": [asdict(c) for c in checks]}, ensure_ascii=False, indent=2))
        else:
            for c in checks:
                print(f"[{c.status}] {c.rule_id}: {c.detail}")
        return 1 if failed else 0

    if args.suite == "auto":
        changed = args.files if args.files is not None else detect_changed_files()
        suites, tests, tasks = route_files(changed)
        commands = [build_gradle_command(tasks, tests)]
    elif args.suite == "all":
        changed = []
        suites = ["coverage", "build"]
        tests = []
        commands = [
            build_gradle_command(SUITE_MAP["coverage"].tasks, ()),
            build_gradle_command(SUITE_MAP["build"].tasks, ()),
        ]
    else:
        changed = []
        rule = SUITE_MAP[args.suite]
        suites = [rule.suite]
        tests = list(rule.tests)
        commands = [build_gradle_command(rule.tasks, tests)]

    if args.dry_run:
        payload = {
            "suites": suites,
            "changed_files": changed,
            "commands": [" ".join(c) for c in commands],
            "dry_run": True,
        }
        if args.json:
            print(json.dumps(payload, ensure_ascii=False, indent=2))
        else:
            print(f"Suítes: {', '.join(suites)}")
            if changed:
                print(f"Arquivos: {', '.join(changed)}")
            for cmd in commands:
                print(f"Comando: {' '.join(cmd)}")
        return 0

    exit_code = 0
    for cmd in commands:
        print(f">>> {' '.join(cmd)}", flush=True)
        proc = subprocess.run(cmd, cwd=REPO_ROOT, check=False)
        if proc.returncode != 0:
            exit_code = proc.returncode
            break

    report = summarize_reports()
    if args.json:
        print(
            json.dumps(
                {
                    "ok": exit_code == 0,
                    "suites": suites,
                    "commands": [" ".join(c) for c in commands],
                    "report": report,
                },
                ensure_ascii=False,
                indent=2,
            )
        )
    elif report:
        print(json.dumps(report, ensure_ascii=False, indent=2))
    return exit_code


if __name__ == "__main__":
    raise SystemExit(main())
