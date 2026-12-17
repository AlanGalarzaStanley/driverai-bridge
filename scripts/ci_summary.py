#!/usr/bin/env python3
"""Genera el resumen verificable de la corrida para GITHUB_STEP_SUMMARY.

Solo informa lo que encuentra en los archivos de la corrida. Si algo falta, lo dice;
nunca completa números que no existen.
"""
import glob
import hashlib
import os
import re
import sys
import xml.etree.ElementTree as ET

LIMITACIONES = """
### Limitaciones (siempre vigentes)
- APK **debug** para piloto controlado. No es una release de producción ni está lista para distribución pública.
- El emulador usa el simulador interno de ofertas. **No prueba Uber, DiDi, Cabify ni inDrive reales.**
- Ninguna capacidad queda “validada en teléfono real” o “en campo” por esta corrida: eso requiere el kit de `docs/VALIDACION_FISICA.md`.
- El índice del Radar es relativo y heurístico; no mide demanda.
"""


def env(k, default="(no disponible)"):
    v = os.environ.get(k, "").strip()
    return v if v else default


def run_url():
    return f"{env('GITHUB_SERVER_URL', 'https://github.com')}/{env('GITHUB_REPOSITORY', '')}/actions/runs/{env('GITHUB_RUN_ID', '')}"


def unit_totals():
    files = glob.glob("app/build/test-results/testDebugUnitTest/*.xml")
    if not files:
        return None
    t = f = e = s = 0
    failed = []
    for p in files:
        r = ET.parse(p).getroot()
        t += int(r.get("tests", 0)); f += int(r.get("failures", 0)); e += int(r.get("errors", 0)); s += int(r.get("skipped", 0))
        for tc in r.iter("testcase"):
            if tc.find("failure") is not None or tc.find("error") is not None:
                failed.append(f"{tc.get('classname')}.{tc.get('name')}")
    return t, f + e, s, failed


def lint_counts():
    p = "app/build/reports/lint-results-debug.xml"
    if not os.path.exists(p):
        return None
    counts = {}
    for issue in ET.parse(p).getroot().iter("issue"):
        sev = issue.get("severity", "?")
        counts[sev] = counts.get(sev, 0) + 1
    return counts


def build():
    sha = env("GITHUB_SHA")
    print(f"## Driver AI · corrida {env('GITHUB_RUN_NUMBER')}")
    print(f"- Commit: `{sha}`")
    print(f"- Rama / ref: `{env('GITHUB_HEAD_REF', env('GITHUB_REF_NAME'))}`")
    print(f"- versionName: `{env('APK_VERSION_NAME')}` · versionCode: `{env('APK_VERSION_CODE')}`")
    print(f"- Corrida: {run_url()}")
    print()
    print("### Pruebas unitarias")
    u = unit_totals()
    if u is None:
        print("- No se encontraron resultados (no se ejecutaron o falló la compilación).")
    else:
        t, fl, sk, failed = u
        print(f"- Ejecutadas: **{t}** · Fallidas: **{fl}** · Omitidas: {sk}")
        for name in failed[:30]:
            print(f"  - FALLÓ `{name}`")
    print()
    print("### Lint")
    lc = lint_counts()
    if lc is None:
        print("- Sin reporte de lint.")
    else:
        print("- " + (", ".join(f"{k}: {v}" for k, v in sorted(lc.items())) if lc else "Sin hallazgos"))
    print()
    print("### APK")
    apk = glob.glob("driverai-debug-*.apk")
    if not apk:
        print("- No se generó el APK.")
    else:
        print(f"- Archivo: `{os.path.basename(apk[0])}` (artefacto `driverai-debug-apk-{env('GITHUB_RUN_NUMBER')}`)")
        print(f"- Tamaño: {env('APK_SIZE')} bytes")
        print(f"- SHA-256: `{env('APK_SHA256')}`")
        print(f"- Firma: {env('SIGNING_KIND')}")
        print(f"- Certificado SHA-256: `{env('APK_CERT')}`")
    print(LIMITACIONES)


def emulator():
    print("### Pruebas instrumentadas (emulador API 30)")
    p = "emulator-artifacts/instrument.txt"
    if not os.path.exists(p):
        print("- No hay salida de instrumentación (el emulador no llegó a correr las pruebas).")
    else:
        txt = open(p, encoding="utf-8", errors="replace").read()
        ok = re.search(r"OK \((\d+) tests?\)", txt)
        bad = re.search(r"Tests run: (\d+),\s+Failures: (\d+)", txt)
        if ok:
            print(f"- Resultado: **OK, {ok.group(1)} pruebas**")
        elif bad:
            print(f"- Resultado: **{bad.group(2)} fallidas de {bad.group(1)}**")
        else:
            print("- Resultado: no se pudo determinar (ver instrument.txt)")
        fails = re.findall(r"INSTRUMENTATION_STATUS: class=(\S+)\nINSTRUMENTATION_STATUS: current=\d+\nINSTRUMENTATION_STATUS: id=\S+\nINSTRUMENTATION_STATUS: numtests=\d+\nINSTRUMENTATION_STATUS: stack=", txt)
        for f in fails[:20]:
            print(f"  - FALLÓ `{f}`")
    if os.path.exists("emulator-apk-sha256.txt"):
        print(f"- APK probado (SHA-256): `{open('emulator-apk-sha256.txt').read().split()[0]}`")
    if os.path.exists("emulator-artifacts/android-version.txt"):
        print(f"- Android del emulador: {open('emulator-artifacts/android-version.txt').read().strip()}")
    shots = sorted(glob.glob("emulator-artifacts/screens/*.png"))
    print()
    print(f"#### Capturas ({len(shots)}) · artefacto `emulator-{env('GITHUB_RUN_NUMBER')}`")
    for s in shots:
        h = hashlib.sha256(open(s, "rb").read()).hexdigest()
        print(f"- `{os.path.basename(s)}` · {os.path.getsize(s)} bytes · SHA-256 `{h}`")


if __name__ == "__main__":
    {"build": build, "emulator": emulator}[sys.argv[1]]()
