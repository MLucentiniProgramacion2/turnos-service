# CU-03: Consultar turnos disponibles

## Objetivo

Que el usuario vea los turnos libres de un profesional en una fecha o en un rango de hasta 7 días,
combinando la **agenda vigente** que informa el catálogo con las **ocupaciones** que informa la
cátedra.

## Actores

- **Principal:** Usuario final, desde la app KMP.
- **Secundarios:** Servicio de catálogo (CU-07 del catálogo), API REST de la cátedra
  (ocupaciones).

## Disparador

El usuario eligió un profesional (desde la búsqueda del catálogo, CU-05 del catálogo) y pide ver
sus turnos para una fecha o una semana.

## Precondiciones

- La app envía un JWT de usuario válido (CU-02).

## Flujo principal

1. La app envía el ID del profesional y el rango `from`–`to`. Si pide un solo día, `from = to`.
2. Turnos valida el token y el rango (DPT-10):
   - `from` no es posterior a `to`;
   - el rango tiene como máximo 7 días;
   - `from` no es anterior a hoy y `to` no supera hoy + 60 días. "Hoy" se calcula en la zona
     horaria de atención configurada.
3. Turnos pide al catálogo la agenda vigente del profesional (CU-07 del catálogo) con su token
   técnico de servicio y el login del usuario en `X-User-Login` (DPT-16).
4. El catálogo responde con el profesional (incluido su estado habilitado), su categoría y sus
   horarios semanales habilitados (`dayOfWeek`, `startTime`, `endTime`, `slotDurationMinutes`).
5. Turnos genera los slots candidatos: para cada fecha del rango y cada horario habilitado de ese
   día de la semana, un slot cada `slotDurationMinutes` desde `startTime`, siempre que el slot
   termine antes o justo en `endTime`.
6. Turnos pide a la cátedra `GET /api/appointment-occupancies?professionalId=…&from=…&to=…` con el
   JWT técnico de la cátedra.
7. Turnos descarta los slots que figuran en las ocupaciones, tanto `CONFIRMED` como `HELD`.
8. Si el rango incluye hoy, turnos descarta los slots cuyo inicio ya pasó.
9. Turnos responde con los datos del profesional y todos los días del rango, cada uno con su
   **estado** (DPT-25) y sus slots libres (hora de inicio y hora de fin). El estado dice por qué el
   día tiene o no tiene turnos, en este orden: `NO_SCHEDULE` (el paso 5 no generó ningún slot ese
   día), `DAY_OVER` (generó slots, pero todos ya empezaron), `FULLY_BOOKED` (quedan slots por
   empezar, pero todos están ocupados) o `AVAILABLE` (queda al menos uno libre).

## Flujos alternativos

- **2a. Sin token, token inválido o vencido:** `401`.
- **2b. Rango inválido** (`from` posterior a `to`, más de 7 días, fecha pasada o fuera del
  horizonte): `400` en `problem+json`. No se llama al catálogo ni a la cátedra (DPT-10).
- **3a. El catálogo no responde, responde 5xx o responde `503` por base vacía** (DP-03 del
  catálogo): `503`, sin reintentos (DPT-11 y DPT-13). No se llama a la cátedra.
- **4a. El profesional no existe en el catálogo:** `404`.
- **4b. El profesional está deshabilitado:** `400`, indicando que el profesional no está
  habilitado. No se ofrecen turnos.
- **5a. Ningún slot del rango está por empezar:** el profesional no tiene horarios habilitados en
  el rango, sus horarios no generan slots, o los de hoy ya empezaron. Cada día queda `NO_SCHEDULE`
  o, si generó slots y ya empezaron todos, `DAY_OVER`, sin slots. Es una respuesta válida y no hace
  falta llamar a la cátedra.
- **6a. La cátedra no responde o responde 5xx:** `503`, sin reintentos porque el usuario está
  esperando (DPT-08). La app puede volver a consultar.
- **6b. La cátedra responde `400 INVALID_DATE_RANGE`:** no debería pasar, porque el paso 2 ya
  validó el rango. Se registra en el log y se responde `500`.
- **6c. La cátedra responde `401` o `403`** (JWT técnico vencido o cuenta técnica mal
  configurada; Spring Security puede responder sin `code`, contrato §13): se registra en el log y
  se responde `503` genérico, sin exponer el motivo técnico (DPT-18).
- **7a. Todos los slots que quedan por empezar en un día están ocupados:** ese día queda
  `FULLY_BOOKED`, sin slots. Es una respuesta válida.

## Postcondiciones

- **De éxito:** el usuario ve los turnos libres en el momento de la consulta. Turnos **no guarda**
  la agenda ni las ocupaciones: la disponibilidad se calcula en cada consulta.
- **De fallo:** el usuario recibe un error `problem+json` y no hay efectos sobre el estado del
  servicio.

## Decisiones del proyecto

- **DPT-10 (rango de fechas):** hasta 7 días por consulta, resueltos con una sola llamada de
  ocupaciones; horizonte desde hoy hasta 60 días adelante (configurable); sin fechas pasadas; en el
  día de hoy se descartan los slots ya iniciados. La zona horaria de atención es configurable por
  variable de entorno, por defecto `America/Argentina/Mendoza`. Un rango inválido se rechaza con
  `400` antes de llamar a la cátedra.
- **DPT-11 (catálogo no disponible):** sin agenda vigente no se calcula disponibilidad: `503`.
- **DPT-13 (llamadas al catálogo):** timeouts de 2 s de conexión y 5 s de lectura, sin
  reintentos.
- **DPT-08 (llamadas a la cátedra):** timeouts de 2 s y 5 s. Las llamadas que el usuario espera
  no se reintentan: si fallan, se responde enseguida y la app puede volver a consultar.
- **DPT-16 (autenticación con el catálogo):** token técnico de servicio con `ROLE_SERVICE`,
  `aud=catalogo-service` e `iss=turnos-service`, y el login del usuario en `X-User-Login` solo para
  trazabilidad. El JWT del usuario no se reenvía.
- **DPT-18 (errores):** los nombres de los `code` propios se fijan en el contrato REST con KMP.
- **DPT-25 (estado de cada día):** cada día de la respuesta informa por qué tiene o no tiene turnos
  (`NO_SCHEDULE`, `DAY_OVER`, `FULLY_BOOKED` o `AVAILABLE`, evaluados en ese orden), para que la
  app distinga "no atiende" de "está todo ocupado" y de "ya pasaron los turnos de hoy". Pedido del
  profesor. Los slots siguen siendo solo los libres: el estado dice el motivo, no muestra los
  ocupados. No cambia cuándo se llama a la cátedra ni los errores.

## Notas

- **Contrato REST:** ruta, respuesta y `code` en [`api-rest.md`](../api-rest.md#cu-03-turnos-disponibles).
- **Implementación (issue #12):**
  - Los límites del rango son inclusivos: 7 días es `to <= from + 6` y el horizonte es
    `to <= hoy + 60`.
  - El paso 8 (descartar los turnos ya iniciados) se hace **antes** del paso 6: el resultado es el
    mismo y, si no queda ningún turno, no se llama a la cátedra (como en 5a). Un turno que empieza
    justo ahora ya empezó.
- **Implementación (issue #19, DPT-25):**
  - El estado de cada día lo decide el modelo (`ProfessionalAvailability`), no el controller: el
    caso de uso le pasa **todos** los slots generados, sin filtrar, y el modelo calcula cuáles ya
    empezaron, cuáles están libres y el estado. Antes le pasaba solo los libres, y con eso no se
    podían distinguir los tres motivos de un día vacío.
  - Dos pasos, como CU-11: `hasUpcomingSlots` dice si hace falta la cátedra; después,
    `withoutOccupancies` (que falla si quedaba algún slot por empezar) u `of` con las ocupaciones.
  - Un horario superpuesto no cambia nada (el paso 5 ya deja un slot por inicio) y un horario que
    no genera slots (duración `<= 0`, `startTime >= endTime`, `startTime` con segundos, o más corto
    que un slot) cuenta como que no atiende: si es el único del día, `NO_SCHEDULE`.
  - Un `professionalId` que no es positivo responde `404` sin consultar al catálogo.
  - Dos horarios del mismo día que generan la misma hora de inicio dejan un solo turno (la cátedra
    identifica el hold por profesional, fecha e inicio): el del horario que empieza antes y, a
    igualdad, el de menor `id`. Turnos con inicios distintos que se pisan se ofrecen los dos; no se
    sabe cómo los trata la cátedra, que valida al crear el hold.
  - Un horario con duración `<= 0`, con `startTime >= endTime` o cuyo `startTime` no es un minuto
    entero no genera turnos: la hora del hold se manda como `HH:mm`.
  - El catálogo o la cátedra fuera de contrato responden `502`; el token de servicio rechazado por el
    catálogo, `503` como en 3a. El `Retry-After` del catálogo se reenvía.
- Un slot ocupado por un hold propio del usuario también aparece como no disponible.
- La disponibilidad es una foto del momento: entre la consulta y la reserva otro cliente puede
  tomar el slot. Por eso la cátedra vuelve a validar al crear el hold (CU-04).
- Coherencia con el catálogo: el filtro "disponibilidad" de la búsqueda del catálogo solo mira si
  el profesional atiende en un día o una franja (DP-01 del catálogo). Los turnos libres reales se
  calculan acá.

## Respaldo en las consignas

- Enunciado §4.2: turnos construye la disponibilidad a partir de horarios y ocupaciones y obtiene
  del catálogo la información vigente.
- Enunciado §5 punto 8: construir y presentar turnos disponibles.
- Enunciado §7: combinar reglas semanales vigentes, ocupaciones y la fecha y el profesional
  elegidos.
- Enunciado §8: con el catálogo no disponible no se inician operaciones que requieran información
  vigente; timeouts y reintentos limitados.
- Contrato §8: `GET /api/appointment-occupancies`, estados `CONFIRMED` y `HELD`; una lista vacía es
  válida.
- Contrato §13 y §13.1: `INVALID_DATE_RANGE`, `503`, rechazos `401`/`403` sin `code`.
- Contrato §17: diagrama de reserva (agenda vigente del catálogo y ocupaciones de la cátedra).
