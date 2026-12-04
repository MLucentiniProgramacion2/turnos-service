package ar.edu.um.programacion2.turnos.reservation.domain.model;

import ar.edu.um.programacion2.turnos.reservation.domain.model.ProfessionalAgenda.AgendaProfessional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * La disponibilidad de un profesional en un rango, en el momento de la consulta (CU-03): el estado de cada día y sus turnos
 * libres. Es una foto: turnos no la guarda y la cátedra vuelve a validar al crear el hold.
 * <p>
 * {@code days} trae <strong>todos</strong> los días del rango, en orden, también los que no tienen turnos: la app arma la
 * semana sin calcular fechas, y cada día dice por qué está vacío ({@link DayStatus}, DPT-25).
 * <p>
 * <strong>El modelo calcula todo a partir de los turnos generados</strong> por la agenda: cuáles ya empezaron, cuáles
 * están ocupados y el estado de cada día. El caso de uso solo orquesta, en dos pasos (como {@code ReconciliationPolicy}
 * de CU-11):
 * <ol>
 * <li>{@link #hasUpcomingSlots} dice si hace falta preguntarle a la cátedra: si no queda ningún turno por empezar, las
 * ocupaciones no cambian nada y no se la llama (CU-03 5a);</li>
 * <li>con la respuesta, {@link #of}; sin haberla llamado, {@link #withoutOccupancies}.</li>
 * </ol>
 * Si el caso de uso recibiera listas ya filtradas, el modelo no podría distinguir "no atiende" de "ya pasaron" ni de
 * "todo ocupado": las tres terminan en una lista vacía.
 */
public record ProfessionalAvailability(AgendaProfessional professional, LocalDate from, LocalDate to, ZoneId zone, List<DailyAvailability> days) {
    public ProfessionalAvailability {
        Objects.requireNonNull(professional, "Falta el profesional");
        Objects.requireNonNull(from, "Falta la fecha desde");
        Objects.requireNonNull(to, "Falta la fecha hasta");
        Objects.requireNonNull(zone, "Falta la zona horaria de atención");
        days = List.copyOf(Objects.requireNonNull(days, "Faltan los días"));
    }

    /**
     * Si queda algún turno por empezar: es lo único que la cátedra puede cambiar. Un turno que empieza justo ahora ya
     * empezó ({@link AppointmentSlot#hasStartedAt}).
     *
     * @param scheduled los turnos que genera la agenda en el rango
     * @param now       la fecha y hora actuales en la zona de atención
     */
    public static boolean hasUpcomingSlots(List<AppointmentSlot> scheduled, LocalDateTime now) {
        Objects.requireNonNull(scheduled, "Faltan los turnos de la agenda");
        Objects.requireNonNull(now, "Falta la fecha y hora actual");
        return scheduled.stream().anyMatch(slot -> !slot.hasStartedAt(now));
    }

    /**
     * La disponibilidad sin haberle preguntado a la cátedra: cada día queda {@link DayStatus#NO_SCHEDULE} o
     * {@link DayStatus#DAY_OVER}.
     *
     * @throws IllegalStateException si queda algún turno por empezar: armarla así ofrecería turnos sin descontar las
     *                               ocupaciones. Es un error de programación del caso de uso
     */
    public static ProfessionalAvailability withoutOccupancies(
        AgendaProfessional professional,
        LocalDate from,
        LocalDate to,
        ZoneId zone,
        List<AppointmentSlot> scheduled,
        LocalDateTime now
    ) {
        if (hasUpcomingSlots(scheduled, now)) {
            throw new IllegalStateException("Quedan turnos por empezar: hay que consultar las ocupaciones");
        }
        // No hay ningún turno por empezar, así que este predicado nunca decide nada.
        return build(professional, from, to, zone, scheduled, now, slot -> false);
    }

    /**
     * La disponibilidad con las ocupaciones de la cátedra.
     *
     * @param scheduled   los turnos que genera la agenda en el rango, sin filtrar
     * @param now         la fecha y hora actuales en la zona de atención
     * @param occupancies lo que informó la cátedra para el rango
     * @throws IllegalArgumentException si hay un turno fuera del rango (error de programación)
     */
    public static ProfessionalAvailability of(
        AgendaProfessional professional,
        LocalDate from,
        LocalDate to,
        ZoneId zone,
        List<AppointmentSlot> scheduled,
        LocalDateTime now,
        OccupancyReport occupancies
    ) {
        Objects.requireNonNull(occupancies, "Faltan las ocupaciones");
        return build(professional, from, to, zone, scheduled, now, occupancies::isOccupied);
    }

    private static ProfessionalAvailability build(
        AgendaProfessional professional,
        LocalDate from,
        LocalDate to,
        ZoneId zone,
        List<AppointmentSlot> scheduled,
        LocalDateTime now,
        Predicate<AppointmentSlot> occupied
    ) {
        Objects.requireNonNull(scheduled, "Faltan los turnos de la agenda");
        Objects.requireNonNull(now, "Falta la fecha y hora actual");
        Objects.requireNonNull(from, "Falta la fecha desde");
        Objects.requireNonNull(to, "Falta la fecha hasta");
        if (from.isAfter(to)) {
            throw new IllegalArgumentException("La fecha desde no puede ser posterior a la fecha hasta");
        }
        if (scheduled.stream().anyMatch(slot -> slot.date().isBefore(from) || slot.date().isAfter(to))) {
            throw new IllegalArgumentException("Hay un turno fuera del rango consultado");
        }
        List<DailyAvailability> days = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            LocalDate day = date;
            days.add(dayOf(day, scheduled.stream().filter(slot -> slot.date().equals(day)).toList(), now, occupied));
        }
        return new ProfessionalAvailability(professional, from, to, zone, days);
    }

    /** El estado de un día, en el orden de {@link DayStatus}: gana la primera regla que se cumple. */
    private static DailyAvailability dayOf(LocalDate date, List<AppointmentSlot> scheduled, LocalDateTime now, Predicate<AppointmentSlot> occupied) {
        if (scheduled.isEmpty()) {
            return new DailyAvailability(date, DayStatus.NO_SCHEDULE, List.of());
        }
        List<AppointmentSlot> upcoming = scheduled.stream().filter(slot -> !slot.hasStartedAt(now)).toList();
        if (upcoming.isEmpty()) {
            return new DailyAvailability(date, DayStatus.DAY_OVER, List.of());
        }
        List<AppointmentSlot> free = upcoming.stream().filter(occupied.negate()).sorted(Comparator.comparing(AppointmentSlot::startTime)).toList();
        if (free.isEmpty()) {
            return new DailyAvailability(date, DayStatus.FULLY_BOOKED, List.of());
        }
        return new DailyAvailability(date, DayStatus.AVAILABLE, free);
    }
}
