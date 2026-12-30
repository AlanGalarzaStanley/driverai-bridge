# DriverAI · Lenguaje único (visual + verbal)

Versión 1 · 17/12/2026 · Para implementar en `app/src/main/java/ar/driverai/bridge/ui/*` y `overlay/*`.
Base: lectura de todo `ui/`, `overlay/OverlayManager.kt`, `intel/Symbols.kt`, `copilot/ShiftCopilot.kt`, las 17 capturas del emulador y los 3 docs.

---

## 1. Idea central y principios

**Idea central:** *Una mirada, una decisión: DriverAI te dice qué hacer, por qué, y cuánto confiar — y vos decidís.*

Toda pantalla y toda tarjeta responde en este orden: **QUÉ** (veredicto o acción) → **CUÁNTO** (un número) → **POR QUÉ** (un motivo) → **QUÉ HAGO** (un botón). El resto es detalle a pedido.

Principios (cada uno con su regla verificable):

1. **Un color, un significado.** Verde/ámbar/rojo existen solo para el veredicto de una oferta. La oportunidad de una zona usa otra escala. El acento solo marca "esto se toca". Si un color aparece con dos significados, es un bug.
2. **Primero la acción, después la letra chica.** Máximo 4 líneas visibles por tarjeta de decisión. Los descargos ("no es ganancia asegurada") se dicen una vez por pantalla con un chip, no en cada párrafo.
3. **Cada dato dice de dónde viene.** Observado, Programado, Histórico, Estimado: siempre con su chip, nunca con frase larga. Si no hay chip, el dato es una cuenta exacta (km, $ anotado).
4. **Una cosa, un nombre.** El glosario (sección 3) es ley. Un término que no está ahí no se usa en la UI.
5. **Mirable manejando.** Número héroe ≥ 34 sp, nada de texto < 13 sp, botones ≥ 56 dp de alto, cero texto gris sobre gris para información que importa.

---

## 2. Arquitectura de información

Hoy: Inicio y Turno (`RadarScreen`) repiten la misma recomendación (`NowCard` usa `ShiftHeroCard(compact=true)`), "Iniciar turno" existe en dos lugares (`HomeScreen.ShiftCard` y `RadarScreen` línea 116), el chat se llama "Copiloto" pero vive fuera de la barra y la guía dice "Terminar turno en Inicio". "Más" mezcla Copiloto, Diagnóstico (latencia p50, Supabase) y Ajustes.

### Pestañas definitivas (4)

| Pestaña | Pregunta del chofer | Arriba (siempre visible) | Abajo / a pedido | Se va |
|---|---|---|---|---|
| **Ahora** (ex Inicio) | "¿Qué hago ya?" | Barra de estado (lector · turno) → Tarjeta de decisión de zona → Última oferta (tarjeta de decisión de oferta) | Botón "Preguntar" (chat) | Tarjeta "Hoy" (va a Plata), "Primeros pasos" pasa a pantalla propia mientras no esté completo |
| **Mapa** (ex Turno/Radar) | "¿Dónde conviene estar en un rato?" | Selector de franja Ahora/+1 h/+2 h → Mapa → Lista Top 3 zonas | "Lo que viene" (eventos programados), Fuentes y clima (colapsado) | "Tu copiloto en tiempo real" (título), tira de métricas (va a Ahora en turno), Bitácora (va a Más › Piloto), tarjeta "Modelo meteorológico" (colapsada en Fuentes) |
| **Plata** (ex Billetera) | "¿Cómo voy hoy?" | Héroe: Cobrado hoy vs meta → Gastos → Balance | Viajes por cobrar (estimado), Semana/mes, Resúmenes importados | Textos de reglas contables (van a un "¿Cómo se calcula?" plegable) |
| **Más** | "Configurar y revisar" | Mis mínimos · Lectura de ofertas · Avisos y voz · Vehículo · Historial de ofertas · Informes | **Avanzado** (fila al final): Diagnóstico, Piloto (bitácora, CSV), Calibración, Simulador, Backend | "Copiloto de jornada" (sale de acá: va a Ahora como "Preguntar"), "Tus datos" y "Control del conductor" como Sections de texto (pasan a una línea de pie) |

Decisión de nombre: **"Plata"** en vez de "Billetera" es la palabra del chofer ("¿cuánta plata hice?"); si el dueño prefiere conservar "Billetera", mantenerla pero usarla igual en todos lados. **Mapa** reemplaza a "Turno" porque "turno" ya es el período de trabajo (Iniciar/Terminar turno) y hoy la pestaña "Turno" no es donde se maneja el turno.

**Turno = estado, no lugar.** Iniciar/Terminar turno vive en un solo lugar: la barra de estado de **Ahora** (y el botón de la notificación). En **Mapa** no hay botón de turno.

**Chat** = pantalla "Preguntar" abierta desde Ahora (botón fijo abajo) y desde el ícono de la barra superior en Mapa. No es pestaña.

**Avanzado** (`DiagnosticsScreen`, calibración, simulador, `ContextCards` servidor, Supabase): detrás de "Más › Avanzado", con aviso "Herramientas para el piloto y soporte". Nada de esto aparece en el flujo del chofer. La tarjeta flotante demo **no** se dispara desde Diagnóstico mientras se ve esa pantalla (captura `tarjeta-demo.png` muestra la tarjeta encima de "Latencia evento→decisión p50=466 ms").

---

## 3. Glosario único

Marca: **DriverAI** (una palabra, D y AI mayúsculas). Prohibido: "Driver AI" (`RadarMapCard.kt:133`), "SIMULADOR DriverAI —" en mayúsculas mixtas (`tarjeta simulador`), "Tarjeta DriverAI" en contentDescription → "Tarjeta de oferta".

| Término definitivo | Definición (1 línea) | Prohibidos en UI |
|---|---|---|
| **oferta** | Pedido que te muestra la app de viajes, antes de aceptar | solicitud, pedido (como sustantivo de la oferta), lectura, "Última lectura automática" |
| **viaje** | Oferta que aceptaste | — (no usar "viaje" para una oferta no aceptada) |
| **tarifa** | Lo que la app ofrece pagar por la oferta | precio, bruto (como sustantivo suelto) |
| **$/km** y **$/h** | En la tarjeta, neto estimado (tarifa − combustible − desgaste) por km/hora totales, con recogida, si hay costos. Si no hay costos, bruto. | "BRUTO / KM", "BRUTO / HORA", "$/H ACEPT.", "Bruto/km" |
| **cobrado** | Plata que anotaste como recibida | "ingreso real", "ingresos anotados", "cobro vinculado", "caja" |
| **por cobrar** | Viaje aceptado sin cobro anotado; vale la tarifa como estimado | "estimación separada", "estimación pendiente" |
| **gasto** | Plata que anotaste como salida | — |
| **balance** | Cobrado − gastos del período | "ganancia", "neto" (salvo en Informes, explicado), "Balance anotado hoy" |
| **mínimos** | Tus $/km, $/h y minutos de recogida máximos | umbrales, "Ajustes y umbrales", "piso teórico" (→ "tarifa mínima para vos") |
| **Conviene / Revisar / No conviene** | Veredicto de una oferta contra tus mínimos | "Resultado", "Cumple los mínimos económicos configurados", "✔/✖" |
| **zona** | Barrio/área del catálogo AMBA | lugar (en selector), "zona de trabajo", "Zona que ves en Uber Driver" |
| **oportunidad** | Qué tan movida se espera una zona, comparada con las otras | demanda, "pedidos" ("donde podría haber más pedidos"), "Radar de demanda", "pulso" |
| **índice** | Número 0–100 de oportunidad. **Relativo entre zonas** | "88/100" como nota, "puntaje", "%" de oportunidad |
| **franja** | Bloque de tiempo del mapa (Ahora, +1 h, +2 h) | "Después", "slot", "Próximas 6 horas" como título |
| **turno** | Tu período de trabajo de hoy, entre Iniciar y Terminar | "jornada", "Copiloto de turno", pestaña "Turno" |
| **dinámica** | Extra que la app de viajes muestra (+$, 1,4x) | surge, "están pagando extra" (ok como frase, no como etiqueta) |
| **evento** | Hecho programado con fuente (partido, show, paro, vuelo, feriado) | señal, "+ Señal", "Picos por eventos y señales", "Señales en uso" |
| **aviso** | Notificación que te manda DriverAI | alerta, "pulso, avisos y bitácora" |
| **Preguntar** (pantalla) / **asistente** | El chat | "Copiloto", "Copiloto · motor local", "Copiloto de jornada", "Respuestas locales por reglas" |
| **recomendación** | Lo que DriverAI sugiere sobre zona (Quedate/Movete/Salí a las…) | "Copiloto de turno", "brief", "Briefing del turno" |
| **Sumar eventos con IA** | Flujo de pegar informe de tu IA | "Usar IA", "Datos con IA", "Actualizar con IA", "Refrescar IA", "Informe predictivo", "Resultado listo" |
| **historial de ofertas** | Lista de ofertas leídas y su estado | "Actividad de ofertas", "Registro", "Abrir Registro para confirmar" |
| **lector** | Lo que lee las ofertas (automático o captura) | "Lectura" como botón, "LECTOR ACTIVO" en mayúsculas, OCR (solo en Avanzado) |
| **Diagnóstico** | Pantalla técnica | "Chequeo", "Chequeo y permisos" |

**Procedencia (4 palabras, siempre las mismas):** **Observado** (lo vio el lector en tus ofertas o pantalla, con "hace N min") · **Programado** (evento con fuente y hora) · **Histórico** (patrón horario o tu historial) · **Estimado** (cuenta de DriverAI: traslado, por cobrar, clima modelado). Prohibido: "hecho con fuente", "patrón horario general", "Dato declarado", "Estimación modelada", "referencia, no medición".

**Confianza:** 3 niveles, palabra corta: **alta · media · baja**. Nunca "Confianza alta (70%)" ni "confianza 85 %" en UI de chofer (porcentajes solo en Avanzado).

---

## 4. Semántica de color (modo oscuro)

Contrastes calculados (WCAG) sobre `bg #0A0F0D` / `surface #121A16`.

### Base
| Token | Hex | Uso | Contraste bg / surface |
|---|---|---|---|
| `bg` | `#0A0F0D` | Fondo app (sin gradiente verde de `MainActivity`) | — |
| `surface` | `#121A16` | Tarjetas | — |
| `surfaceRaised` | `#1A241F` | Tarjeta héroe, celdas de métrica | — |
| `outline` | `#2A3530` | Bordes 1 dp (solo en tarjetas secundarias) | — |
| `text` | `#F2F5F3` | Todo dato y título | 17,6 / 16,1 |
| `text2` | `#B4C0BA` | Motivos, etiquetas | 10,3 / 9,4 |
| `text3` | `#8E9A94` | Hora de actualización, pie. **Nunca** información de decisión | 6,6 / 6,1 |

### A. Decisión (solo veredicto de oferta y métricas vs tus mínimos)
| Token | Hex | Contraste bg / surface | Texto sobre relleno |
|---|---|---|---|
| `decConviene` | `#5FE3A1` | 12,0 / 11,0 | `#05200F` (10,7) |
| `decRevisar` | `#FFC266` | 12,1 / 11,1 | `#2A1A00` |
| `decNoConviene` | `#FF7B82` | 7,7 / 7,1 | `#2A0508` |

Siempre con palabra + forma (no solo color): Conviene = bloque relleno; Revisar = borde 2 dp + relleno 12 %; No conviene = borde 2 dp sin relleno. Prohibido usar estos tres hex para: oportunidad, ingresos ($ cobrado hoy sale en `text`, no verde), gastos (hoy ámbar en `TodayCard`), botones, eyebrows, estado del lector.

### B. Intensidad de oportunidad (escala secuencial violeta, una sola tinta)
| Nivel (índice) | Token | Hex | Contraste bg | Marca en mapa |
|---|---|---|---|---|
| Baja (< 35) | `opp1` | `#737E98` | 4,8 | punto 8 dp |
| Media (35–59) | `opp2` | `#8A82E8` | 5,9 | punto 12 dp |
| Alta (60–79) | `opp3` | `#A99BFF` | 8,1 | punto 16 dp + halo |
| Muy alta (≥ 80) | `opp4` | `#E0D9FF` | 14,3 | punto 20 dp + halo + etiqueta |

Más claro = más oportunidad; el tamaño refuerza (daltonismo). Reemplaza `RadarColors` (rojo `#E53935`, naranja, amarillo `#FDD835`, azul) en `RadarMapCard.kt:69`. El "88/100" pasa a `opp4`, nunca rojo. Mapa: agua `#0F1517`, tierra `#151C1A`, costa `#2A3530` (el agua azul actual compite con los puntos). Eventos: **cuadrado blanco con borde `text`** y letra (P partido, S show, X paro, V vuelo); se elimina el magenta `#E040FB` y el rombo violeta "Ubicación aprox." pasa a cuadrado con borde punteado.

### C. Procedencia (forma + palabra; color neutro)
| Chip | Forma | Color |
|---|---|---|
| Observado | punto lleno ● | `text` sobre `surfaceRaised` |
| Programado | cuadrado □ (mismo que el mapa) | `text` |
| Histórico | reloj de línea (ícono `Schedule`) | `text2` |
| Estimado | "≈" | `text2`, borde punteado |

La procedencia nunca usa color de decisión ni acento.

### D. Acento (interacción y marca)
`accent #7CC4FA` (celeste; 10,2 / 9,4), `onAccent #06131F` (9,9 sobre accent). Uso exclusivo: botón primario, pestaña seleccionada, link, "tu zona" en el mapa (anillo), progreso de meta. Se retira el mint `#62E6A4` como acento: hoy es a la vez acento, `Green`, `success` y "conviene" (`Theme.kt`: `success = mint`, `AccentMint = mint`), por eso en Inicio el pill CONVIENE, el "$19.200/h", los botones y los títulos de eyebrow son el mismo verde.

**Recomendación de zona** (Quedate/Movete/Prepárate): no usa verde. Confianza alta/media → acento; baja / Sin señal fuerte / Elegí tu zona → `text2` con borde `outline`. Reemplaza `shiftColor()` en `ShiftCopilotUi.kt:63` (hoy "QUEDATE" sale ámbar = "revisar", captura `turno-ahora.png`).

Avisos de sistema (lector apagado, informe vencido): `decRevisar` está prohibido; usar tarjeta **Aviso** (sección 6) con `text` + ícono.

---

## 5. Tipografía, espaciado, radios

Fuente del sistema (Roboto), números tabulares (`fontFeatureSettings = "tnum"`) en toda cifra.

| Rol | sp / alto de línea | Peso | Uso |
|---|---|---|---|
| `hero` | 40 / 44 | ExtraBold, -0,5 | Número clave de la tarjeta de decisión ($8.540, $19.200/h, 88) |
| `verdict` | 26 / 30 | Bold, MAYÚSCULAS, +0,5 | CONVIENE / MOVETE A PALERMO |
| `title` | 20 / 26 | SemiBold | Título de pantalla y de tarjeta |
| `body` | 17 / 24 | Regular | Motivo, respuestas del chat |
| `label` | 15 / 20 | Medium | Etiquetas de métrica, botones, chips |
| `caption` | 13 / 18 | Regular | Mínimo absoluto: hora de actualización, pie |

Se eliminan: `labelSmall 10 sp` (pills, eyebrows, StripCell), `bodySmall 12 sp` (todo `SectionCaption`), labels de barra a 10 sp (`MainActivity.kt`: pasar a 13 sp), eyebrows MAYÚSCULAS de `ScreenTitle` ("TU ESPACIO", "CENTRO DE DECISIÓN", "TU CONFIGURACIÓN").

Espaciado (grilla 4 dp): `xs 4 · sm 8 · md 12 · lg 16 · xl 24 · xxl 32`. Margen de pantalla 16 dp. Entre tarjetas 12 dp. Dentro de tarjeta 16 dp.
Radios: control 12 dp, tarjeta 16 dp, héroe 20 dp, chip 999. (Hoy hay 12, 14, 16, 18, 20, 22, 28.)
Alturas: botón primario 56 dp, secundario 48 dp, mínimo táctil 48×48 dp. Tarjeta flotante: botones 52 dp.

---

## 6. Componentes canónicos

### 6.1 Tarjeta de decisión (`DecisionCard`) — una sola gramática
```
┌──────────────────────────────────────┐
│ [VEREDICTO / ACCIÓN]      [chip conf]│  verdict 26 sp + color (A o acento)
│ NÚMERO CLAVE   unidad                │  hero 40 sp
│ Un motivo, máx. 2 líneas  [chip proc]│  body 17 sp, text2
│ [ Acción primaria ]  [secundaria]    │  56 dp
└──────────────────────────────────────┘
```
Máximo 4 bloques, motivo ≤ 2 líneas (≤ 70 caracteres). "Ver detalle" abre hoja inferior.

| Variante | Veredicto | Número | Motivo | Acción |
|---|---|---|---|---|
| Oferta (flotante, Ahora) | CONVIENE · REVISAR · NO CONVIENE | $/h (o $/km si no hay minutos); tarifa en `title` al lado | el mínimo que decide: "$813/km · tu mínimo $500" | "La acepté" / "Corregir" |
| Zona (Ahora) | QUEDATE · MOVETE A X · SALÍ 23:40 A X · SIN SEÑAL FUERTE | índice de la zona destino o "≈ 12 min" de traslado | 1 motivo + chip procedencia | "Voy" / "Me quedo" (en turno) · "Ver mapa" |
| Mapa (ficha de zona) | nombre de zona | índice + nivel | motivo principal + chip | "Cerrar" |

### 6.2 Chip de procedencia
`[● Observado · hace 4 min]` 32 dp alto, label 15 sp. Un solo chip por motivo. Texto ≤ 24 caracteres.

### 6.3 Chip de confianza
`Confianza alta` / `media` / `baja`, sin %; 3 rayitas (▮▮▮ / ▮▮▯ / ▮▯▯) en `text2`.

### 6.4 Métrica (`Metric`)
Etiqueta (label 15 sp, `text2`, frase normal, no MAYÚSCULAS) arriba; valor (title 20 sp o hero) abajo; opcional chip. Sin caption. Máx. 3 métricas por fila; en 320 dp, 2.

### 6.5 Lista de motivos
Hasta 3 ítems en la hoja de detalle (1 en tarjeta). Cada ítem: ícono de procedencia + frase ≤ 70 car. Sin "·" como viñeta inicial (hoy `"· $it"` en `ShiftHeroCard`).

### 6.6 Estado vacío
Título (title) + 1 frase de qué hacer (body) + 1 botón. Ej. mapa sin datos: "Todavía no hay datos para esta franja" / "Probá con Ahora o sumá eventos de hoy" / [Sumar eventos con IA]. Hoy (`radar-sin-datos.png`) el vacío sale en rojo y muestra la leyenda igual: quitar ambas cosas.

### 6.7 Botones
- **Primario**: relleno `accent`, texto `onAccent`, 56 dp, label 15 sp SemiBold, uno por pantalla/tarjeta. Verbo en imperativo, ≤ 18 caracteres (hoy "Actualizar con IA" se corta en 2 líneas, `inicio.png`).
- **Secundario**: borde `outline` 1 dp, texto `text`, 48 dp.
- **Terciario**: solo texto `accent` para "Ver detalle", "Cerrar".
- Destructivo: texto `decNoConviene` solo dentro de diálogos de confirmación.

### 6.8 Aviso (`Notice`)
Fila con ícono (info o alerta) + 1 frase + acción opcional. Fondo `surfaceRaised`, sin color de decisión. Máx. 1 aviso visible por pantalla; si hay más, "2 avisos" plegable.

### 6.9 Barra de estado (nueva, arriba de Ahora)
`[● Lector activo]  [Turno 1 h 20 · Terminar]`. Reemplaza el `StatusPill` "LECTOR APAGADO" ámbar y la Section "Turno" con "Resultado listo".

### 6.10 Pie de honestidad (una vez por pantalla)
Una línea caption: "El índice compara zonas. No promete viajes ni plata. Vos decidís." Reemplaza las ≥ 8 variantes repetidas (sección 7).

---

## 7. Voz y tono

Fórmula: **[Acción en imperativo] + [por qué, con un número] + [chip de procedencia/confianza]**. Voseo, frases ≤ 12 palabras, sin "Basado en:", sin paréntesis, sin dobles negaciones, sin MAYÚSCULAS salvo el veredicto. El descargo va en el pie (6.10), no en la frase.

| # | Archivo | Antes | Después |
|---|---|---|---|
| 1 | `HomeScreen.kt` ShiftCard / `status.label` | "Resultado listo" | "Lector activo · esperando ofertas" |
| 2 | `HomeScreen.kt` | botón "Lectura" | "Cómo leer ofertas" (en Más) |
| 3 | `HomeScreen.kt` NowCard | "Sin datos en vivo de hoy: el copiloto usa patrones y fuentes públicas." | Chip `Histórico` + Aviso "Sin eventos de hoy · Sumar con IA" |
| 4 | `HomeScreen.kt` NowCard | "Mejor zona de la franja: Microcentro (35)" | (eliminar: lo dice la tarjeta) |
| 5 | `HomeScreen.kt` | "Actualizar con IA" / "Abrir turno" | "Sumar eventos" / "Ver mapa" |
| 6 | `HomeScreen.kt` ShiftCard | "Tarifas ofrecidas: $X · $Y/h estimado · no son cobros." | Métricas "Aceptado $X ≈" y "$/h ≈ $Y" con chip Estimado |
| 7 | `HomeScreen.kt` | "INGRESOS ANOTADOS" | "Cobrado hoy" |
| 8 | `RadarScreen.kt:96` | "TURNO / Tu copiloto en tiempo real" | "Mapa" (título solo) |
| 9 | `RadarScreen.kt:116` | "Iniciar turno: activar pulso, avisos y bitácora" | (se va; turno vive en Ahora) "Iniciar turno" |
| 10 | `RadarScreen.kt:133` | "+ Señal" | "Anotar dinámica" |
| 11 | `RadarScreen.kt` | "Usar IA" / "Refrescar IA" | "Sumar eventos con IA" |
| 12 | `RadarScreen.kt:119` | "Ranking de esta franja · tocá \"¿Por qué?\" para ver el motivo" | "Mejores zonas ahora" |
| 13 | `RadarScreen.kt` caption | "Actualizado 23:13 · sin informe IA de hoy · clima y fuentes públicas en Detalles" | "Actualizado 23:13" (el resto, en Fuentes) |
| 14 | `ShiftCopilotUi.kt` ShiftHeroCard | "Basado en: hecho con fuente · índice relativo, no es cantidad de viajes ni ganancia asegurada. Vos decidís." | Chip `Programado` + pie 6.10 |
| 15 | `ShiftCopilot.kt:290` | "Ninguna zona cercana está claramente mejor (Recoleta: 30)." | "Ninguna zona cerca está mejor" |
| 16 | `ShiftCopilot.kt:206` | "Índice de oportunidad ~42 % mayor que quedarte en X en los próximos 30 min, ya descontado el viaje vacío. No es ganancia asegurada." | "Más movida que X, aun con el viaje vacío" + chip conf. (el % fuera: no es porcentaje de nada tangible) |
| 17 | `ShiftCopilot.kt` clima | "Probabilidad de lluvia 80 % en las próximas horas (toda la ciudad) (Palermo, índice 30)" | "Lluvia probable en las próximas horas" + chip `Estimado` |
| 18 | `ShiftCopilot.kt:26` | "SIN SEÑAL FUERTE" / "ELEGÍ TU ZONA" | "SEGUÍ DONDE ESTÁS" / "¿DÓNDE ESTÁS?" (botón: elegir zona) |
| 19 | `ShiftCopilotUi.kt` Strip | "$/H ACEPT." / "estim. · ref. $X" | "$/h ≈" / "tu mínimo $X" |
| 20 | `ShiftCopilotUi.kt` | "Bitácora del piloto · 1 recomendación · 0 con respuesta" | (Más › Avanzado › Piloto) "Recomendaciones de hoy: 1 · respondiste 0" |
| 21 | `RadarMapCard.kt:133` | "Dónde podría haber más pedidos. Driver AI recomienda; vos decidís." | (eliminar; pie 6.10) |
| 22 | `RadarMapCard.kt:216` | "Mejor estimada 23:00: Palermo · Patrón horario general · 88/100" | "Palermo · 88" en `opp4` + chip `Histórico` |
| 23 | `RadarMapCard` ficha | "Índice relativo 0–100 entre zonas; no es demanda medida. Motivo principal: patrón horario general. Confianza alta (70%) …" (7 líneas) | "Muy alta · 88" / "Suele moverse a esta hora" [Histórico] [Confianza alta] |
| 24 | `RadarMapCard` ficha evento | 12 líneas (lugar, tipo, inicio, finalización, impacto, capacidad, "Dato declarado: No verificado · Fuente pública"…) | "Boca vs Racing · La Bombonera" / "Termina ≈ 23:10 · salida de gente 23:00–00:20" [Programado] / "Ver fuente" |
| 25 | `radar-sin-datos.png` | "Sin datos suficientes para esta franja" (rojo) | Estado vacío 6.6 |
| 26 | `CopilotScreen.kt:154` | "Copiloto · Contexto de tu jornada" / "Datos con IA" | "Preguntar" / "Sumar eventos" |
| 27 | `CopilotScreen` card | "Respuestas locales por reglas · Sin IA: responde con tus datos y reglas fijas…" | Chip "En el teléfono" en el encabezado |
| 28 | Respuesta "¿Cómo voy hoy?" (`copiloto.png`) | bloque de 8 líneas ("En Billetera anotaste $0 de ingresos y $0 de gastos; diferencia $0, no ganancia neta…") | Respuesta = mini tarjeta: "Vas 0 % de tu meta" (hero) / Cobrado $0 · Gastos $0 · Por cobrar $0 (3 métricas) / "Todavía no anotaste cobros" / [Anotar cobro] |
| 29 | `OverlayManager.kt:103` | "BRUTO / HORA", "BRUTO / KM" | "$/h", "$/km" |
| 30 | `OverlayManager.kt:134` | "Cumple los mínimos económicos configurados." / "Bruto por km $813/km ≥ mínimo $500/km." | "$813/km · tu mínimo $500" |
| 31 | `OverlayManager.kt:155` | "Bruto: no descuenta combustible ni desgaste." | (a "Ver detalle"; se dice una vez en onboarding) |
| 32 | `OverlayManager.kt:148,160` | "Lectura: leído de pantalla · Uber." | chip "● Uber · leído" (o "Manual") |
| 33 | `OverlayManager.kt:266` | "Confirmar que la acepté" / "CORREGIR" | "La acepté" / "Corregir" |
| 34 | `OverlayManager.kt:283` | "Aceptación guardada. La tarifa figura como estimación en Billetera; no es un cobro real." | "Anotado como por cobrar · Deshacer" |
| 35 | `OverlayManager.kt:287` | "Este viaje ya tiene otra decisión registrada. Revisá Registro…" | "Ya estaba anotado. Revisalo en Historial" |
| 36 | `EvaluateScreen.kt:70` | "CENTRO DE DECISIÓN · Evaluar oferta · Modo manual / demo" | "Cargar oferta a mano" |
| 37 | `EvaluateScreen` | "Demo A / Demo B / Parcial" | "Ejemplo bueno / Ejemplo malo / Faltan datos" (solo si no hay ofertas reales) |
| 38 | `WalletScreen.kt:238` | "+ Ingreso real" | "Anotar cobro" |
| 39 | `WalletScreen.kt:183` | "Viajes aceptados · estimación separada" | "Por cobrar" |
| 40 | `ToolsScreen.kt:30` | "TU ESPACIO · Más herramientas · Configuración, actividad y privacidad" | "Más" |
| 41 | `DiagnosticsScreen.kt:81` | "Chequeo · Permisos y módulos locales · Uber no verificado en un teléfono real" | "Diagnóstico" (en Avanzado) |
| 42 | `HomeScreen.kt` onboarding paso 4 | "Actualizá el radar con IA" | "Sumá los eventos de hoy (opcional)" |
| 43 | `Symbols.kt:19–26` | "⚽ 🎤 🚢 📅 ☔ ⛔" (emojis en títulos de evento) | Ícono Material monocromo o letra del marcador (P, S, V, X); **ningún emoji** |
| 44 | `Symbols.kt:6` | "✔ CONVIENE" / "✖" | "CONVIENE" + forma del bloque (6.1) |
| 45 | `AiUpdateScreen.kt:180` | "Listo: 1 señal cargada al Radar." / "INFORME CARGADO" | "Listo: 1 evento sumado al mapa" |

---

## 8. Pantalla por pantalla

### Ahora (`HomeScreen.kt`)
1. Barra de estado (6.9): lector + turno (Iniciar/Terminar acá, única vez en la app).
2. Tarjeta de decisión de **zona** (ShiftHero sin `Section` envolvente; sin "Copiloto de turno" de título).
3. Tarjeta de decisión de **última oferta**; vacío: "Cuando llegue una oferta, la ves acá" + [Cargar a mano] terciario.
4. En turno: fila de 3 métricas (Turno 1 h 20 · $/h ≈ · Cobrado hoy) — viene de `ShiftPerformanceStrip`.
5. Aviso (máx. 1): lector apagado / sin eventos de hoy.
6. Botón fijo abajo: "Preguntar".
Se elimina: "DriverAI" + fecha como encabezado (fecha a la barra de estado si hace falta), tarjeta "Hoy" (→ Plata; queda solo "Cobrado hoy" en la fila 4), "Mejor zona de la franja", "Próximo: …" (→ Mapa › Lo que viene), botón "Lectura".

### Primeros pasos (pantalla propia, no tarjeta)
Pantalla completa hasta completar o "Más tarde". 3 pasos (no 4): Tus mínimos → Cómo leer ofertas → Probar con una oferta de ejemplo. "Sumar eventos con IA" sale de onboarding (es diario, no de configuración). Explicar acá, una vez: si hay costos cargados, "$/km y $/h son el neto estimado"; si no, se ve el bruto. "Vos decidís: DriverAI no acepta ni rechaza viajes". Título "Listo en 5 minutos" se mantiene.

### Mapa (`RadarScreen.kt`, `RadarMapCard.kt`)
1. Título "Mapa" + "Estoy en: Palermo ▾" (chip, 48 dp).
2. Selector de franja: "Ahora · +1 h · +2 h" (hoy "Después" es ambiguo).
3. Mapa (escala violeta, eventos cuadrados blancos, tu zona anillo celeste). Leyenda en 1 fila: "más claro = más movida" + "□ evento".
4. Top 3 zonas: fila = nombre · índice (`opp`) · chip procedencia. Tap → ficha (6.1 variante mapa) como hoja inferior, no debajo del mapa.
5. "Lo que viene" (eventos Programados), 1 línea por evento: "23:10 · Boca vs Racing · La Boca".
6. "Fuentes y clima" plegable (contiene Modelo meteorológico, Estado de fuentes, Cómo leer, atribución Open-Meteo CC BY 4.0).
7. Pie 6.10. Acciones secundarias: "Sumar eventos con IA", "Anotar dinámica".
Se elimina: tarjeta "Ahora" duplicada con ShiftHero (ya está en Ahora), botón Iniciar turno, tira de métricas, Bitácora, "Picos por eventos y señales" (fusionar en Lo que viene), "Próximas 6 horas" (el selector de franja lo cubre).

### Plata (`WalletScreen.kt`)
1. Héroe: "Cobrado hoy $X" (hero, `text`) + barra de meta en acento "62 % de $15.000".
2. Fila: Gastos · Balance.
3. Botones: [Anotar cobro] primario · [Anotar gasto] secundario · "Importar resumen" terciario.
4. "Por cobrar" (n viajes, $ ≈, chip Estimado) → Historial.
5. Movimientos de hoy.
6. Semana y mes; "¿Cómo se calcula?" plegable con las 4 reglas contables que hoy son captions (líneas 142–147, 181, 227).
Se elimina: verde para ingresos y ámbar para gastos (ambos `text`; gastos con signo "−").

### Preguntar (`CopilotScreen.kt`)
Encabezado: "← Preguntar" + chip "En el teléfono" (o "Con IA" si `Usar IA en el servidor`). 4 preguntas rápidas como chips: "¿Cómo voy hoy?", "¿Dónde me paro?", "¿Me convenía la última?", "¿Cuánto me falta?". Respuesta = 1 frase héroe + hasta 3 métricas + 1 acción (ver #28). Regla para `CopilotEngine`/`UnifiedCopilotEngine`: devolver estructura `{titular, métricas[≤3], motivo, acción}` en vez de párrafo; máx. 3 oraciones si es texto libre. Voz: botón 56 dp con ícono micrófono, no texto "Voz".

### Más (`ToolsScreen.kt`)
Lista de filas 56 dp, sin descripciones grises: Mis mínimos · Cómo leer ofertas · Avisos y voz · Vehículo · Historial de ofertas · Informes · Privacidad · **Avanzado ›** (Diagnóstico, Piloto: bitácora y CSV, Calibración, Simulador, Probar servidor). `SettingsScreen` se parte por esas filas; "Supuestos", "Margen", "Clave TheSportsDB", "Tolerancia a la incertidumbre" van a Avanzado.

### Tarjeta flotante (`OverlayManager.kt`)
```
CONVIENE                         –  ×     (verdict 24 sp, bloque relleno decConviene)
$23.291/h          $8.540                 (hero 36 sp + tarifa 20 sp)
$813/km · tu mínimo $500                  (body 17 sp, el motivo que decide)
[ La acepté ]     [ Corregir ]   ● Uber   (52 dp)
```
4 líneas fijas. Recogida solo si es el motivo de REVISAR/NO CONVIENE ("Recogida 9 min · tu máximo 6"). Calificación, dinámica incluida, piso teórico, ganancia estimada, km totales, "Bruto: no descuenta…", "Lectura: …" → "Ver detalle" (abre la app). Compacta: solo línea 1 + $/h. Quitar `✔`. Las tiles con color por umbral (`OverlayMetricColor`) se mantienen solo en detalle; en la tarjeta, el color es solo del veredicto.

### Historial de ofertas (`HistoryScreen.kt`)
Cada fila: veredicto (chip A) · tarifa · hora · estado (Aceptada / Completado / Cobrado). Bloque explicativo largo de arriba (línea 63) → "¿Cómo se calcula?".

---

## 9. Implementación priorizada

| # | Cambio | Impacto | Riesgo | Archivos |
|---|---|---|---|---|
| 1 | Tokens nuevos: `DriverPalette` (base, `dec*`, `opp1–4`, `accent`), separar `AccentMint` de `Green`; `verdictColor` con `dec*` | Muy alto | Bajo (alias) | `ui/Theme.kt`, `overlay/OverlayMetricColor.kt` |
| 2 | Escala de oportunidad violeta + tamaño; mapa neutro; eventos cuadrados; "88" en `opp4` | Muy alto | Bajo | `ui/RadarMapCard.kt` (`RadarColors`), `ui/RadarScreen.kt` (`levelColor`) |
| 3 | `shiftColor()` sin verde/ámbar (acento / neutro) | Alto | Bajo | `ui/ShiftCopilotUi.kt` |
| 4 | Tipografía: subir `bodySmall`→13, `labelSmall`→13, labels de barra 13 sp, `hero` 40 sp; sacar eyebrows | Alto | Bajo | `ui/Theme.kt`, `ui/MainActivity.kt` |
| 5 | Glosario: reemplazo de textos #1–45 (strings), quitar emojis y ✔/✖ | Alto | Bajo (revisar tests UI por `testTag`/texto) | `intel/Symbols.kt`, `overlay/OverlayManager.kt`, `copilot/ShiftCopilot.kt`, `ui/*` |
| 6 | Tarjeta flotante a 4 líneas + "Ver detalle" | Muy alto | Medio (vistas clásicas, accesibilidad) | `overlay/OverlayManager.kt` |
| 7 | Componentes `DecisionCard`, `ProvenanceChip`, `ConfidenceChip`, `Metric`, `Notice`, `EmptyState`, `HonestyFooter` en Theme; `ShiftHeroCard` y `LatestOfferCard` pasan a `DecisionCard` | Alto | Medio | `ui/Theme.kt` (o `ui/Components.kt` nuevo), `ui/ShiftCopilotUi.kt`, `ui/HomeScreen.kt` |
| 8 | Renombrar pestañas (Ahora, Mapa, Plata, Más) y turno único en barra de estado de Ahora | Alto | Medio (tests `tab_*`, guía) | `ui/MainActivity.kt`, `ui/HomeScreen.kt`, `ui/RadarScreen.kt`, `docs/GUIA_PILOTO_CHOFERES.md` |
| 9 | Más + Avanzado; Diagnóstico/Bitácora/Calibración/Supabase fuera del flujo | Medio | Bajo | `ui/ToolsScreen.kt`, `ui/SettingsScreen.kt`, `ui/DiagnosticsScreen.kt`, `ui/ShiftCopilotUi.kt` (`CopilotLogSection`) |
| 10 | Mapa: ficha en hoja inferior, Lo que viene unificado, Fuentes plegable, estado vacío | Medio | Medio | `ui/RadarScreen.kt`, `ui/RadarMapCard.kt`, `ui/ContextCards.kt` |
| 11 | Preguntar: respuestas estructuradas + chips de preguntas | Medio | Medio (motor) | `ui/CopilotScreen.kt`, `copilot/CopilotEngine.kt`, `copilot/UnifiedCopilotEngine.kt` |
| 12 | Plata: héroe + "¿Cómo se calcula?"; colores neutros | Medio | Bajo | `ui/WalletScreen.kt` |
| 13 | Primeros pasos a pantalla propia, 3 pasos | Medio | Bajo | `ui/HomeScreen.kt` (`FirstStepsCard`) |

Regla de control para cada PR: (a) ningún hex fuera de `DriverPalette`; (b) ningún `fontSize` < 13 sp; (c) ningún término de la columna "Prohibidos" (agregar un test de lint simple con `rg` sobre `ui/`, `overlay/`, `copilot/`); (d) ninguna tarjeta de decisión con más de 4 bloques.

---

## Estética (2026-12-17)

El lenguaje ordena qué se dice; la estética decide cómo se siente. Dirección: **tablero de instrumentos de noche**. Pocas luces, cada una con sentido; superficies que se apilan sin dibujar cajas.

- **Tipografía:** Manrope (SIL OFL 1.1, `docs/licencias/Manrope-OFL.txt`), cinco pesos estáticos en `res/font`, cifras tabulares (`tnum`) para que los números no bailen. Se usa en la app, en el mapa y en la tarjeta flotante.
- **Número héroe:** 46 sp, ExtraBold, interletra negativa. Es lo primero que se lee.
- **Veredicto:** píldora con punto, 15 sp ExtraBold, mayúsculas con aire. La forma sigue distinguiendo: Conviene relleno, Revisar borde y tinte, No conviene solo borde.
- **Superficies (`Modifier.driverSurface`):** degradé vertical apenas perceptible, borde hairline blanco al 8 %, radios 14 (control), 20 (tarjeta) y 26 (héroe). La tarjeta de decisión suma un halo del color de su tono en la esquina superior: se percibe el veredicto antes de leerlo.
- **Fondo (`Modifier.driverBackdrop`):** noche con un halo celeste arriba a la izquierda y uno violeta tenue a la derecha.
- **Agrupación:** etiquetas de grupo (`Overline`) en mayúsculas chicas, fuera de la tarjeta. Las métricas del turno van en una sola pieza con divisores hairline.
- **Iconografía:** propia (`ui/DriverIcons.kt`), trazo de 1,75 sobre grilla de 24, puntas redondeadas. Cada procedencia tiene ícono: Observado ojo, Programado calendario, Histórico reloj, Estimado ondas.
- **Movimiento:** punto vivo que late cuando el lector está activo; barra inferior con rayita animada; tarjetas que cambian de tamaño con suavidad. Nada parpadea ni distrae manejando.
- **Marca:** isotipo de una ruta en perspectiva que forma una A y converge en el horizonte. Ícono adaptativo con versión monocromo.
