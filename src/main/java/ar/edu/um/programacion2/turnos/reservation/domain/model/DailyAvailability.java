package ar.edu.um.programacion2.turnos.reservation.domain.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * Un día de la disponibilidad: su estado y los turnos libres, ordenados por hora de inicio.
 * <p>
 * {@code slots} son solo los turnos que se pueden reservar; el estado dice por qué no hay ninguno. Por eso el constructor
 * exige que {@code status} sea {@link DayStatus#AVAILABLE} <strong>si y solo si</strong> hay turnos: la respuesta no puede
 * decir "con turnos libres" sin ninguno, ni "todo ocupado" con alguno.
 */
public record DailyAvailability(LocalDate date, DayStatus status, List<AppointmentSlot> slots) {
    public DailyAvailability {
        Objects.requireNonNull(date, "Falta la fecha");
        Objects.requireNonNull(status, "Falta el estado del día");
        slots = List.copyOf(Objects.requireNonNull(slots, "Faltan los turnos"));
        if ((status == DayStatus.AVAILABLE) == slots.isEmpty()) {
            throw new IllegalArgumentException("Un día " + status + " no puede tener " + slots.size() + " turnos libres");
        }
        if (slots.stream().anyMatch(slot -> !slot.date().equals(date))) {
            throw new IllegalArgumentException("Hay un turno de otro día");
        }
    }
}
