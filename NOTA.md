# Nota de entrega · Andén

1. Decisión: `PanelState` pasa a guardar la flota completa (`fleet`) y el id seleccionado (`selectedId`); la lista visible (`rows`) y la ficha (`detail`) se derivan de ahí. La validación de la API se movió al repositorio (`validarRonda`), antes de escribir en SQLite.
2. Síntoma: `rows` era a la vez la copia de datos y la lista mostrada (filtrar la pisaba) y `detail` guardaba una copia del robot, así que al pasar de A a B la ficha seguía mostrando Recepción 76 %.
3. Revisadas: tabla `reviewed` aparte (la flota se borra en cada ronda), alta idempotente con CONFLICT_IGNORE y migración SQLite v1→v2 en `onUpgrade`.
4. Filtro y selección en `SavedStateHandle`: sobreviven a la rotación sin volver a pedir a la red.
5. Prueba 1 · Entrada: ronda A con la ficha de G1-02 abierta. Acción: reiniciar el simulador con `b` y Actualizar flota. Resultado: la ficha pasa a Ascensor · 22 % sin cerrarse y GO2-07 desaparece de la lista.
6. Prueba 2 · Entrada: ronda B aceptada. Acción: reiniciar con `invalida` y Actualizar flota. Resultado: «Ronda rechazada: AMR-03 informa batería 145 %…», la lista conserva la ronda B, también al cerrar y reabrir la app.

## Evidencia (dispositivo: motorola edge 40)

**1. Priorizar visitas**

| Filtro activo | Tras rotar | Sin red, filtro desactivado | Sin red, lectura fallida |
|---|---|---|---|
| ![](capturas/1a-filtro-bateria-baja.png) | ![](capturas/1b-filtro-tras-rotacion.png) | ![](capturas/1c-sin-red-filtro-desactivado.png) | ![](capturas/1d-sin-red-lectura-fallida.png) |

**2. Seguir una unidad entre rondas**

| G1-02 en ronda A | G1-02 tras pasar a B | GO2-07 en ronda A | Ficha cerrada en B (GO2-07 retirada) |
|---|---|---|---|
| ![](capturas/2a-ficha-g1-02-ronda-a.png) | ![](capturas/2b-ficha-g1-02-ronda-b.png) | ![](capturas/2c-ficha-go2-07-ronda-a.png) | ![](capturas/2d-ficha-cerrada-unidad-retirada.png) |

**3. Recordar la inspección**

| Marcada como revisada | Tras actualizar | Tras cerrar y reabrir sin red |
|---|---|---|
| ![](capturas/3a-g1-02-marcada-revisada.png) | ![](capturas/3b-revisada-tras-actualizar.png) | ![](capturas/3c-revisada-tras-reinicio-sin-red.png) |

**4. Proteger la integridad del registro**

| Ronda `invalida` rechazada | Copia válida tras reiniciar | Ronda `vacia` aceptada |
|---|---|---|
| ![](capturas/4a-ronda-invalida-rechazada.png) | ![](capturas/4b-copia-valida-tras-reinicio.png) | ![](capturas/4c-ronda-vacia-aceptada.png) |
