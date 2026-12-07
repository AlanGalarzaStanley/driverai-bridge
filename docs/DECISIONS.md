# Decisiones de producto/ingeniería

## 2026-11-27 — Cobro en un toque

- **Decisión:** Permitir pasar de `ACCEPTED` a `PAID` en una sola acción (`confirmCollected`) con el monto de la oferta precargado.
- **Por qué:** El chofer no puede hacer 6 pasos al volante. El ingreso sigue requiriendo confirmación humana.
- **Alternativa descartada:** Mantener COMPLETED obligatorio; generaba fricción sin valor.
- **Riesgo:** Confirmar el monto de la oferta cuando el cobro real difiere. Mitigación: botón «Otro monto / más tarde» y corrección en Registro.

## 2026-11-27 — No auto-aceptar viajes

- Sin cambios: la app nunca toca la UI de Uber/DiDi/Cabify/inDrive.

## 2026-12-06 — Candidata piloto `release/piloto-2026-12-06`

### D-F0-01 · Base e integración
- **Decisión:** rama propia desde `feature/v2-necesaria` (`88301a1`) + merge `--no-ff` de `fix/radar-final-polish` (`cc7176b`, idéntica a `product/copiloto-unificado-2026-12-04`, PR #15/#16).
- **Por qué:** era la línea más completa (copiloto unificado + mapa nativo) y ya pasaba unitarias; las otras ramas de Radar tenían el mismo `RadarMapGeo`.
- **Descartado:** `fix/lectura-cobro-firma` (código anterior a v2, superado); solo se rescataron los nombres de secretos de firma. `fix/radar-map-visible-validation` (PR #14): su aviso de eventos sin ubicación se reimplementó dentro del Radar único.
- **Consecuencia:** PR #14, #15 y #16 quedan cubiertas por esta PR; se pueden cerrar después de revisarla.

### D-F1-01 · Tres estados de reconocimiento
- **Decisión:** el parser devuelve OFERTA / INCOMPLETA / NO_ES_OFERTA, con regla y campos encontrados/faltantes. Pantallas de ganancias, historial y actividad sin contexto de pedido se descartan.
- **Por qué:** distinguir “no hay oferta” de “hay oferta pero falta un dato” evita tanto tarjetas falsas como tarjetas con ceros inventados.
- **Consecuencia:** INCOMPLETA muestra “Revisar” y puede justificar un OCR; NO_ES_OFERTA nunca.

### D-F1-02 · OCR automático con motivo y espera creciente
- **Decisión:** el OCR automático solo corre con motivo (indicios de oferta, ventana nueva, cambio de contenido) y duplica la espera tras cada intento sin oferta (hasta 60 s). El OCR automático no muestra avisos de error; el manual sí.
- **Por qué:** antes se disparaba con cada cambio de contenido cada 4 s y mostraba errores en pantalla: batería y ruido.
- **Descartado:** apagar el OCR automático (perdía ofertas que accesibilidad no ve).

### D-F1-03 · Ocultar tarjeta cuando la oferta desaparece
- **Decisión:** tras 2 lecturas sin oferta dentro de la misma ventana, se oculta la tarjeta.
- **Por qué:** causa raíz del test intermitente del emulador (`accesibilidad_simulador_extremoAExtremo`): la tarjeta solo se limpiaba al cambiar de ventana y dependía del auto-ocultado de 25 s.

### D-F2-01 · Un solo Radar, geografía en un solo lugar
- **Decisión:** `RadarMapGeo` (datos) + `RadarMapLayout` (cálculo puro) + `RadarMapCard` (dibujo). El toque usa el mismo diseño calculado que el dibujo.
- **Por qué:** permite probar en JVM proyección, agua, separación, etiquetas y toques, y elimina el mapa con grilla/diagonales falsas.
- **Descartado:** WebView/Leaflet (requiere red, no se puede probar en CI, ya no está en esta base); “modo calles reales” (fuera de alcance del piloto).
- **Consecuencia:** encuadre núcleo lat −34.50…−34.74, lon −58.56…−58.20; San Isidro, Morón, Lomas, Ezeiza y La Plata van al borde con flecha y valor.

### D-F2-02 · Coordenadas de recintos aproximadas
- **Decisión:** se agregaron 12 recintos sin coordenadas propias (Ducó, Lanús, Florencio Sola, Maradona AJ, Vicente López, Tigre, Único LP, UNO, Bosque, Defensa, Centenario, Barracas) con precisión aproximada (±500 m).
- **Por qué:** sin ellas, sus eventos caían en el centro genérico de la zona.
- **Riesgo:** no se verificaron contra una fuente cartográfica oficial. Es un mapa esquemático; verificar antes de usar para navegación (no es su función).

### D-F2-03 · Paleta única de niveles
- **Decisión:** Muy alta ≥80 rojo, Alta ≥60 naranja, Media ≥35 amarillo, Baja <35 azul en mapa, leyenda, fichas y listas.
- **Descartado:** la paleta anterior (verde/menta para alto) que contradecía al mapa.

### D-F3-01 · Copia de seguridad
- **Decisión:** JSON versionado con SHA-256; reemplazo total en una transacción con copia previa para deshacer; no se exporta la clave deportiva.
- **Descartado:** fusionar registros (riesgo de duplicar cobros).

### D-F3-02 · Firma y binario validado
- **Decisión:** firma estable opcional vía secretos `DRIVERAI_KEYSTORE_BASE64`, `DRIVERAI_KEYSTORE_PASSWORD`, `DRIVERAI_KEY_ALIAS`, `DRIVERAI_KEY_PASSWORD`; sin secretos, firma debug. El emulador prueba el mismo APK que compila el job build.
- **Por qué:** antes el emulador recompilaba: el APK publicado no era exactamente el probado.
- **Riesgo abierto:** con firma estable, confirmar en la primera corrida que el APK de pruebas instrumentadas se firma con la misma clave.

### D-F4-01 · Paso “Probá el lector” en primeros pasos
- **Decisión:** 4 pasos; el nuevo abre la oferta de prueba y se marca solo cuando el lector automático reconoce una oferta (`readerVerifiedAt`).
- **Por qué:** el conductor confirma que el lector funciona en su teléfono antes de salir a trabajar.
