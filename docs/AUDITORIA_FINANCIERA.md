# Auditoría financiera — 2026-12-20

Alcance: todo lo que toca dinero en DriverAI. Billetera y ledger (`MoneyLedgerRepository`, `DriverRecords.kt`, `WalletScreen`), el ciclo de cobro de viajes (Oferta → Tomada → Terminada → Cobrada, en `HistoryRepository` y `HistoryScreen`), neto/hora/km y turno (`ShiftCalculator`), estimado por cobrar, costo por km, reserva de desgaste (`VehicleWear`), objetivo diario (Inicio y copiloto), resumen semanal, informe de flota y CSV (`Insights`, `FleetReport`), y la copia de seguridad (`Backup`, `BackupSection`, `DataIntegrity`).

Rama: `perplexity/consol-finanzas-2026-12-20`, creada desde `perplexity/consolidacion-2026-12-20` (bf37d14). Tests nuevos: `app/src/test/java/ar/driverai/bridge/FinancialIntegrityTest.kt` (23) y uno en `DataAndCopilotTest`. Las decisiones están en `docs/DECISIONS.md` (D-F7-FIN-01 a D-F7-FIN-08).

## Regla no negociable: sin cobro confirmado no hay ingreso

**Resultado: se cumple, y ahora tiene una prueba de punta a punta.** Detectar una oferta (lector u OCR), marcarla como tomada desde la tarjeta flotante o completar el viaje no crean ningún `MoneyEntry`. El ingreso entra a Plata por tres caminos, y los tres exigen que el conductor cargue el importe a mano:

1. «Registrar cobro real» en el historial: solo se puede si el viaje está `COMPLETED` (o `PAID`, para corregirlo).
2. «Anotar cobro» en Plata.
3. Importar un resumen de la app: hay que tildar «Confirmo que este monto ya fue recibido/liquidado».

La tarifa ofrecida se muestra aparte, como «Por cobrar». Test: `cicloOfertaTomadaTerminadaCobrada_soloElCobroConfirmadoEsIngreso`.

## Hallazgos

| ID | Severidad | Archivo | Problema | Arreglo | Test |
|---|---|---|---|---|---|
| FIN-01 | Alta | `data/DriverRecords.kt`, `data/Repositories.kt` | La billetera hacía `takeLast(3000)` al guardar. Al pasar los 3000 movimientos se borraban en silencio los más viejos y cambiaban los totales de meses anteriores. | Nunca se descarta nada. El tope sube a 10.000 y, al llegar, se rechaza el alta con un mensaje claro (`LEDGER_FULL`). El viaje sigue «terminado» y no queda cobrado a medias. | `billeteraLlena_rechazaEnVezDeBorrarMovimientosViejos` |
| FIN-02 | Alta | `insights/Insights.kt`, `insights/FleetReport.kt` | El resumen semanal y el informe de flota sumaban los importes crudos. Ignoraban el período de los resúmenes importados y la regla de la billetera que no suma un cobro individual ya cubierto por un resumen de la misma plataforma. Resultado: ingresos contados dos veces y totales distintos de los de Plata. | Los dos usan `MoneyLedgerRepository.summarizeRange`, la misma regla que Plata, en centavos. | `informeSemanalYFlota_noDuplicanCobrosCubiertosPorResumenImportado` |
| FIN-03 | Alta | `data/Backup.kt` | Al importar solo se revisaba que el JSON fuera legible. Una copia con checksum recalculado podía meter importes negativos, absurdos (1e12) o con más de dos decimales, ids repetidos o períodos invertidos. | Se validan los datos con las mismas reglas que al cargar a mano (`checkMoney`, `checkHistory`). Si algo falla, se rechaza la copia entera y no se toca nada. Deshacer una importación sigue andando aunque los datos previos del teléfono no cumplan las reglas nuevas. | `backup_rechazaImportesInvalidosAunqueElChecksumSeaCorrecto`, `backup_deshacerFuncionaAunqueLosDatosPreviosNoCumplanLasReglasNuevas`, `backup_manipuladoOVersionNuevaSeRechazaYNoTocaNada` |
| FIN-04 | Media | `ui/WalletScreen.kt`, `data/DriverRecords.kt` | «Anotar cobro/gasto» no era idempotente: un doble toque en Guardar lanzaba dos corrutinas y guardaba el cobro dos veces. | Cada apertura del diálogo genera un `requestId` que pasa a ser el id del movimiento. Repetirlo no hace nada. Además, el botón se deshabilita mientras guarda. | `altaManual_idempotentePorRequestId` |
| FIN-05 | Media | `data/Repositories.kt` | Si se corregía el cobro de un viaje al día siguiente, el ingreso se pasaba al día de la corrección: el día original quedaba en $0 y el nuevo, inflado. | La corrección conserva la hora del cobro original y solo cambia el importe. Sigue siendo idempotente: un solo movimiento por viaje. | `corregirCobro_alDiaSiguienteNoMueveElIngresoDeDia`, `cobroDeViaje_dobleToqueYReintentoNoDuplican` |
| FIN-06 | Media | `data/Money.kt` (`MoneyTime`), Plata, Inicio, Copiloto, Informes | Los cortes de día usaban la zona del teléfono (`systemDefault`), y el Radar usaba la de Buenos Aires. Con el teléfono mal configurado (por ejemplo en UTC), los cobros de 21 a 24 h caían en el día siguiente. | Toda la plata usa `America/Argentina/Buenos_Aires`: hoy, semana, mes, CSV y horas de los movimientos. | `corteDeDia_usaBuenosAiresAunqueElTelefonoEsteEnUtc` |
| FIN-07 | Media | `ui/HomeScreen.kt`, `ui/CopilotScreen.kt`, `ui/ShiftCopilotUi.kt` | Con un turno nocturno (por ejemplo de 20 a 4 h), «Cobrado hoy» y el progreso de la meta volvían a cero a medianoche, en pleno turno. Además, sin turno abierto el copiloto presentaba todo el historial como «En el turno». | Jornada: si el turno abierto empezó ayer y tiene menos de 20 h, se suma desde ese día y la etiqueta pasa a «Cobrado jornada». Sin turno, el copiloto recibe `shift = null`. | `turnoQueCruzaMedianoche_laJornadaArrancaElDiaDelTurno`, `copiloto_sinTurnoAbiertoNoPresentaElHistorialComoTurno` |
| FIN-08 | Baja | `ui/WalletScreen.kt`, `engine/OfferEvaluator.kt` (`Fmt.arsCents`) | Plata redondeaba cada cifra a pesos. Ejemplo: cobrado $100, gastos $1 y balance $100 (100,40 − 0,60 = 99,80). La pantalla no cuadraba. | Los importes reales de Plata y del historial se muestran con centavos cuando los hay (`$1.234,50`, punto de miles). Las estimaciones siguen en pesos enteros. | `visualizacion_conCentavosYPuntoDeMiles_balanceCuadra` |
| FIN-09 | Baja | `data/DriverRecords.kt` (`MoneyAmountParser`) | Se rechazaban importes pegados con espacio duro o fino (`$ 1.234,50` copiado de una app). | Se limpian U+00A0 y U+202F. Las reglas estrictas no cambian: siguen rechazados el signo, `1,234`, `1e5`, NaN y 0. | `parserEsAr_aceptaFormatosRealesYRechazaBasura` |
| FIN-10 | Baja | `ui/HistoryScreen.kt` | Al corregir un cobro de $10.000.000 o más, el campo aparecía con `1,0E7`, que no se puede volver a leer. | `MoneyCents.editText` (BigDecimal sin notación científica). | `textoDeEdicion_reparseaIgual` |
| FIN-11 | Baja | `insights/Insights.kt` (`csvCell`) | La protección contra fórmulas en CSV existía para `= + - @`, pero no cubría tabulador, retorno de carro, espacios iniciales ni los signos de ancho completo (`＝`). Además, un `\r` suelto no se entrecomillaba. | Se agregan esos casos (criterio OWASP). Los números puros como `-1500.00` siguen sin prefijo. | `csv_neutralizaFormulasIncluidasTabulacionYEspacios` |
| FIN-12 | Baja | `data/Repositories.kt` (`ShiftCalculator`, `PendingTripEstimateSummary`) | Las tarifas y los cobros del turno se sumaban en Double, sin filtrar. Un NaN de una lectura rota contaminaba el bruto y el $/h, y un cobro negativo restaba. | Las sumas se hacen en centavos y se descartan los valores no finitos, negativos o absurdos. | `turno_ignoraTarifasYCobrosInvalidos` |
| FIN-13 | Baja | `data/VehicleWear.kt` | La reserva de desgaste aceptaba costos negativos o NaN y km/mes NaN. | Un costo inválido cuenta como «no cargado» y los km inválidos se toman como 0. | `desgaste_ignoraCostosYKmInvalidos` |
| FIN-14 | Baja | `data/Money.kt` (`PaymentSanity`), Plata, Historial | Un cero de más al tipear (80.000 en vez de 8.000) se guardaba sin advertencia. | Doble confirmación si el cobro es 3 veces la tarifa ofrecida o más, o si un movimiento llega a $1.000.000. No bloquea: pide un segundo «Sí, guardar». | `dobleConfirmacion_paraImportesSospechosos` |
| FIN-15 | Baja | `data/DriverRecords.kt`, `ui/WalletScreen.kt` | Borrar un movimiento manual no se podía deshacer. | `restore(entry)` es idempotente y vuelve a guardar el mismo id. En Plata aparece «Deshacer» después de borrar. Los cobros vinculados a un viaje se siguen corrigiendo desde el historial. | `borrarYDeshacer_restauraElMismoMovimientoUnaSolaVez` |
| FIN-16 | Baja | `data/DriverRecords.kt` | `add()` aceptaba un tipo y una categoría cruzados (un ingreso como «Combustible»). | Se exige que la categoría corresponda al tipo. No se aplica al importar copias, para no rechazar datos viejos. | `altaManual_categoriaDebeCoincidirConElTipo` |
| FIN-17 | Info | `data/Money.kt`, `data/DriverRecords.kt` | Los importes se guardan como `Double`. | Se mantiene el formato guardado (D-F7-FIN-01). La aritmética pasa a `Long` en centavos y, al leer, se normaliza al valor canónico. Los inválidos se conservan, pero no se suman y se informan. | `sumaEnCentavos_sinErroresDeRedondeo`, `migracion_importesLegadosSeNormalizanSinPerderDatos`, `importesInvalidosNoEntranPorNingunaPuerta` |
| FIN-18 | Info / límite | `data/Backup.kt` | El SHA-256 detecta daños y ediciones, pero no prueba autenticidad: quien edite el archivo puede recalcular la suma. | No hay arreglo criptográfico, porque un HMAC necesita un secreto compartido entre teléfonos (ver D-F7-FIN-06). La mitigación es FIN-03, que valida los datos aunque el checksum sea correcto. | `backup_manipuladoOVersionNuevaSeRechazaYNoTocaNada` |

## Verificado sin cambios

- Importación atómica: `Backup.restore` escribe todo en una sola transacción de DataStore y guarda antes una copia de los datos actuales para poder deshacer.
- Versión de esquema: se rechazan las copias de una versión más nueva y las de versión menor a 1.
- Checksum: cualquier cambio en `entries` que no recalcule la suma se rechaza.
- Datos dañados al arrancar: `DataIntegrity` aparta la clave ilegible antes de cualquier escritura, así un `decode` vacío no pisa la billetera.
- Resúmenes importados: el anti-duplicado (por huella, por plataforma + período + importe y por solapamiento) ya existía. Ahora compara en centavos.
- Costo por km: `OfferEvaluator` ya descartaba ajustes de costo inválidos (`costSettingsInvalid`).

## Pendiente y límites

- Las pruebas instrumentadas (emulador) no se corrieron en local. Dependen de la CI del PR.
- Si un teléfono con una versión vieja tiene importes inválidos en Plata, su copia se exporta, pero al importarla se rechaza (FIN-03). Al exportar, la app avisa «no pasa la verificación».
- El CSV de Plata no incluye plataforma ni período de los resúmenes importados. No se cambió el formato de columnas para no romper planillas existentes.
