# Roadmap corto (actualizado 2026-12-06)

Hecho en `release/piloto-2026-12-06` (implementado y probado en CI/emulador; **no** en teléfono real):
- Copia de seguridad exportar/importar con verificación y deshacer.
- Firma estable preparada (script + secretos); falta que el propietario la active.
- Radar único: mapa esquemático con agua, 4 niveles, fichas de zona/evento, selector de franja.
- Lector con 3 estados (oferta / incompleta / no es oferta), OCR controlado, diagnóstico exportable.

Siguiente, en orden:
1. **Validación física** (bloqueante): kit de `VALIDACION_FISICA.md` en 1–2 teléfonos con Uber, DiDi, Cabify e inDrive.
2. **Activar firma estable** antes de repartir a 5–10 conductores (evita desinstalar y perder datos).
3. **Ajustar el lector** con los diagnósticos anonimizados que vuelvan del piloto.
4. **Calibrar el Radar** con ofertas observadas por franja y zona (muestra mínima declarada).
5. **Copiloto con IA**: desplegar la función con límite de uso y probar con un modelo real (apagado por defecto hasta entonces).
6. Guía del informe IA externa en 6 pasos, si el piloto muestra que la de 3 no se entiende.
