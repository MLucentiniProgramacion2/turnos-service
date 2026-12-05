package ar.edu.um.programacion2.turnos.reservation.domain.model;

/**
 * Por qué un día de la disponibilidad tiene o no tiene turnos (CU-03, DPT-25): así la app distingue "no atiende" de
 * "está todo ocupado" sin calcular nada.
 * <p>
 * Se evalúa <strong>en este orden</strong>, y gana el primero que se cumple. El orden importa porque cada conjunto está
 * incluido en el anterior (libres ⊆ por empezar ⊆ generados): un día sin turnos tampoco tiene turnos por empezar, y un día
 * terminado tampoco tiene libres.
 * <ol>
 * <li>{@link #NO_SCHEDULE}</li>
 * <li>{@link #DAY_OVER}</li>
 * <li>{@link #FULLY_BOOKED}</li>
 * <li>{@link #AVAILABLE}</li>
 * </ol>
 * Solo {@link #AVAILABLE} tiene turnos para ofrecer.
 */
public enum DayStatus {
    /** La agenda vigente no genera ningún turno ese día: no atiende, o sus horarios no generan turnos reservables. */
    NO_SCHEDULE,
    /** La agenda genera turnos, pero todos ya empezaron. Solo puede pasar hoy. */
    DAY_OVER,
    /** Quedan turnos por empezar, pero la cátedra los informa todos ocupados (confirmados o retenidos por un hold). */
    FULLY_BOOKED,
    /** Queda al menos un turno libre. */
    AVAILABLE,
}
