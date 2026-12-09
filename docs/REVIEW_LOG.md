# Registro de revisión hostil

Cada fase se revisa buscando lo que puede salir mal antes de darla por cerrada. "Abierto" = queda pendiente y está documentado.

## F0 — Auditoría (2026-12-06)
- Ramas verificadas: `feature/v2-necesaria` `88301a1`; `fix/radar-final-polish` = `product/copiloto-unificado-2026-12-04` `cc7176b`; `fix/radar-map-visible-validation` `612f3d1`; `fix/lectura-cobro-firma` `6d99adc`; `main` `814498e` (no tocada).
- CI de `cc7176b`: corrida 149 falló en emulador y la 150 pasó con el mismo SHA → prueba intermitente, no "verde".
- Radar previo: grilla y diagonales decorativas que parecían calles, río no geográfico, 3 niveles, sin toque en zonas, eventos como círculos, encuadre comprimido, texto literal `$unmappedSignalCount` visible.
- El emulador recompilaba el APK: lo publicado no era exactamente lo probado.

## F1 — Lector
- Hallado: la tarjeta solo se ocultaba al cambiar de ventana. Corregido con `shouldClearOffer` (2 lecturas sin oferta).
- **Hallado en CI (corrida 151):** igual quedaba visible en el simulador. Causas: (a) el servicio leía la propia tarjeta flotante de DriverAI (mismo paquete que el simulador) y sus importes contaban como indicio de oferta; (b) si la app no emitía más eventos, nunca llegaba la segunda lectura. Corregido: se excluyen las ventanas superpuestas propias y se agenda una lectura de confirmación a 1,2 s. En Uber real (otro paquete) (a) no aplica; (b) sí.
- OCR automático sin control → ahora con motivo y espera creciente.
- Abierto: textos de Uber/DiDi/Cabify/inDrive reales no se validaron. Los fixtures de la batería son representativos, no capturas reales.

## F2 — Radar
- Hallado en CI (corrida 151): los eventos de prueba no caían en la franja "Ahora" (ventana de impacto = salida del público). Era un error de los datos de prueba, no de la app; se corrigieron los horarios y se documentó la regla en el test.
- Revisión visual de capturas en 320 dp: horas del selector cortadas ("Próxima hora ·") → ahora título y hora en dos líneas. "Confianza: confianza alta" repetido → "Confianza alta (70%)".
- Riesgo: coordenadas de 12 recintos aproximadas (±500 m) sin verificar contra cartografía oficial.
- Riesgo: la etiqueta "tu zona" puede tapar un punto vecino (se permite por prioridad).

## F3 — Datos, firma y CI
- Copia de seguridad: archivo con huella SHA-256; corrupto o de otra versión → se rechaza sin tocar datos; deshacer disponible. No se exporta la clave deportiva.
- Firma estable: depende de que el propietario genere la clave y cargue 4 secretos. Abierto: confirmar que con firma estable el APK de pruebas también se firma igual.
- El resumen de CI muestra SHA, versión, tamaño, SHA-256 y firma.

## F4 — Onboarding
- Paso "Probá el lector" se marca solo con una lectura automática real, no al tocar el botón.
- Guía del informe IA externa: pasó de 3 a 6 pasos cortos (copiar pedido, pegar en tu IA, copiar respuesta, pegar en DriverAI, revisar, cargar). Los pasos se marcan de a pares según la etapa real de la pantalla; no se inventa progreso.

## F5 — Copiloto con IA
- Cliente y función escritos; apagado por defecto; sin claves en la app. **No desplegado ni probado con un modelo real.** Pruebas solo con servidor de prueba local.
- Riesgo: función pública sin límite de uso → costo. Documentado en `COPILOTO_IA.md`.

## F6 — Backend real, firma estable y distribución (2026-12-06)
- `driverai-copiloto` desplegado (v3) con Groq `openai/gpt-oss-120b`; 4/4 consultas reales `ok:true`. Prompt corregido tras ver "alta demanda" con confianza alta sobre el índice relativo.
- Migración `driverai_copiloto_uso` aplicada (límite diario). Advisor: solo aviso informativo esperado (RLS sin políticas, a propósito).
- Hallazgo de seguridad previo: tablas de conductores accesibles con la clave pública. Migración propuesta, no aplicada (falta autorización específica). Ver D-F5-04.
- Firma estable: app y APK de pruebas firmados con la misma clave (verificado con apksigner localmente).
- Local: 229 pruebas unitarias, 0 fallas; contrato en vivo (2 pruebas) OK; lint 0 errores.
## Inteligencia de demanda — primera revisión de CI (2026-12-09)

- La primera corrida de la rama falló en `AiReportAndPilotTest.informeIA_entraAlRadarYQuitaElAvisoDePatronGeneral`: el test usaba un fixture fechado el 25/11/2026, pero `IntelRepository.allSignals` usaba el reloj real de CI (09/12/2026), por lo que el informe de IA se descartó correctamente como vencido.
- Corrección: el test ahora pasa su reloj fixture explícito (`now`) a `allSignals`; no se debilitó ni cambió la política de caducidad de producción.
- Resultado de la nueva corrida: pendiente. No hay APK candidata de esta revisión hasta que la corrida completa apruebe.
