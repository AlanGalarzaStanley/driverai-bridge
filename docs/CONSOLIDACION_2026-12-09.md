# Consolidación 2026-12-09 · versión definitiva

## Problema
Había ~30 ramas y varias PRs abiertas con trabajo superpuesto (piloto, fusión de demanda, lectura/cobro, plan del día, cockpit simbólico). `main` quedó atrasada.

## Línea base elegida (stack de producto)
1. `release/piloto-2026-12-06` — APK publicado, firma estable, copiloto, radar, lector.
2. `feature/demand-intelligence-fusion` — frescura de señales, heatmap manual, prompt estratégico.
3. `feature/demand-fusion-provenance-2026-12-08` — evidencia tipada, dedup, destino honesto (CI 185 verde).
4. `feature/cockpit-simbolico-turno-2026-12-08` — SymbolLanguage, glanceLine, prompt sin senales vacías innecesarias.

## Incorporado desde ramas divergentes
- `fix/lectura-cobro-firma` (merge): Plan del día (DayPlan + UI), integridad de datos al arranque, cobro desde ACCEPTED en un toque, SIGNING en criollo. Conflictos de OfferPipeline/Radar/Home resueltos **a favor del stack de demanda/piloto** (diagnóstico, latencia, OCR gate, dedupe).

## No fusionado a ciegas (documentado, no perdido)
- `manus/premium-driver-cockpit` — estética premium; revisar en una PR visual aparte si aporta sobre el piloto.
- `claude/plan-del-dia` / `feature/plan-dia` — gran parte ya está vía lectura/plan; diffs residuales de UI de color se pueden cherry-pick si faltan.
- Ramas `gpt/*` antiguas y `feature/v2-necesaria` — ya subsumidas en el piloto.
- `main` — no se toca hasta validar esta definitiva en CI + dispositivo.

## Criterio de conflictos
Si dudaba entre “código más nuevo de demanda” y “simplificación de lectura”, ganó el de demanda + piloto (más tests y CI verde reciente).

## Siguiente paso
CI en esta rama → APK → validación física del lector y del radar. Solo entonces promover a `release/piloto` o `main`.
