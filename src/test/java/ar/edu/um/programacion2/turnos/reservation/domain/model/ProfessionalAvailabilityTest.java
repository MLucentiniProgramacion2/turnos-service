package ar.edu.um.programacion2.turnos.reservation.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import ar.edu.um.programacion2.turnos.reservation.domain.model.ProfessionalAgenda.AgendaCategory;
import ar.edu.um.programacion2.turnos.reservation.domain.model.ProfessionalAgenda.AgendaProfessional;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * La disponibilidad por día y su estado (CU-03, DPT-25). El modelo recibe los turnos <strong>generados</strong> por la
 * agenda, sin filtrar, y decide solo: cuáles ya empezaron, cuáles están ocupados y el estado de cada día.
 * <p>
 * "Ahora" es el lunes 14/12/2026 a las 09:30 de la zona de atención. Las ocupaciones se arman a mano: no hay reloj ni
 * puertos.
 */
class ProfessionalAvailabilityTest {

    private static final LocalDate LUNES = LocalDate.parse("2026-12-14");
    private static final LocalDate MARTES = LUNES.plusDays(1);
    private static final LocalDateTime AHORA = LocalDateTime.parse("2026-12-14T09:30:00");
    private static final ZoneId MENDOZA = ZoneId.of("America/Argentina/Mendoza");
    private static final AgendaProfessional PROFESIONAL = new AgendaProfessional(202, "Ana", "Gomez", true, new AgendaCategory(1, "Clínica", true));

    // -------------------------------------------------------------------------------------------------------------
    // Los cuatro estados
    // -------------------------------------------------------------------------------------------------------------

    @Test
    void unDiaSinTurnosGeneradosEsNoScheduleAunqueOtroDiaTengaTurnos() {
        DailyAvailability lunes = dia(conOcupaciones(LUNES, MARTES, turnos(MARTES, "09:00")), LUNES);

        assertThat(lunes.status()).isEqualTo(DayStatus.NO_SCHEDULE);
        assertThat(lunes.slots()).isEmpty();
    }

    @Test
    void unDiaConTodosSusTurnosYaEmpezadosEsDayOver() {
        DailyAvailability lunes = dia(sinOcupaciones(LUNES, LUNES, turnos(LUNES, "08:00", "08:30", "09:00")), LUNES);

        assertThat(lunes.status()).isEqualTo(DayStatus.DAY_OVER);
        assertThat(lunes.slots()).isEmpty();
    }

    @Test
    void unTurnoQueEmpiezaJustoAhoraYaEmpezoAsiQueSiEsElUltimoElDiaEsDayOver() {
        DailyAvailability lunes = dia(sinOcupaciones(LUNES, LUNES, turnos(LUNES, "09:00", "09:30")), LUNES);

        assertThat(lunes.status()).isEqualTo(DayStatus.DAY_OVER);
        // Un segundo antes, el de 09:30 todavía se ofrece.
        ProfessionalAvailability unSegundoAntes = ProfessionalAvailability.of(
            PROFESIONAL,
            LUNES,
            LUNES,
            MENDOZA,
            turnos(LUNES, "09:00", "09:30"),
            AHORA.minusSeconds(1),
            ocupaciones(LUNES, LUNES)
        );
        assertThat(unSegundoAntes.days().getFirst().status()).isEqualTo(DayStatus.AVAILABLE);
        assertThat(inicios(unSegundoAntes.days().getFirst())).containsExactly("09:30");
    }

    @Test
    void unDiaConLosTurnosYaEmpezadosYLosQueQuedanOcupadosEsFullyBooked() {
        // 09:00 y 09:30 ya empezaron; el de 10:00 está retenido por un hold.
        ProfessionalAvailability disponibilidad = conOcupaciones(LUNES, LUNES, turnos(LUNES, "09:00", "09:30", "10:00"), retenido(LUNES, "10:00"));

        DailyAvailability lunes = dia(disponibilidad, LUNES);
        assertThat(lunes.status()).isEqualTo(DayStatus.FULLY_BOOKED);
        assertThat(lunes.slots()).isEmpty();
    }

    @Test
    void unDiaConTodosLosTurnosOcupadosEsFullyBookedConfirmadosORetenidos() {
        ProfessionalAvailability disponibilidad = conOcupaciones(
            MARTES,
            MARTES,
            turnos(MARTES, "09:00", "09:30"),
            confirmado(MARTES, "09:00"),
            retenido(MARTES, "09:30")
        );

        assertThat(dia(disponibilidad, MARTES).status()).isEqualTo(DayStatus.FULLY_BOOKED);
    }

    @Test
    void conUnSoloTurnoLibreElDiaEsAvailableYTraeSoloEse() {
        ProfessionalAvailability disponibilidad = conOcupaciones(
            MARTES,
            MARTES,
            turnos(MARTES, "09:00", "09:30", "10:00"),
            confirmado(MARTES, "09:00"),
            retenido(MARTES, "10:00")
        );

        DailyAvailability martes = dia(disponibilidad, MARTES);
        assertThat(martes.status()).isEqualTo(DayStatus.AVAILABLE);
        assertThat(inicios(martes)).containsExactly("09:30");
    }

    @Test
    void hoyConTurnosYaEmpezadosYOtrosLibresEsAvailableConLosQueQuedan() {
        DailyAvailability lunes = dia(conOcupaciones(LUNES, LUNES, turnos(LUNES, "09:00", "09:30", "10:00", "10:30")), LUNES);

        assertThat(lunes.status()).isEqualTo(DayStatus.AVAILABLE);
        assertThat(inicios(lunes)).containsExactly("10:00", "10:30");
    }

    // -------------------------------------------------------------------------------------------------------------
    // El orden de evaluación: NO_SCHEDULE, DAY_OVER, FULLY_BOOKED, AVAILABLE
    // -------------------------------------------------------------------------------------------------------------

    @Test
    void elOrden_unDiaSinTurnosNoEsDayOverAunqueTampocoTengaTurnosPorEmpezar() {
        // Sin turnos generados, la lista de "por empezar" también está vacía: mirar eso primero daría DAY_OVER.
        assertThat(dia(sinOcupaciones(LUNES, MARTES, List.of()), MARTES).status()).isEqualTo(DayStatus.NO_SCHEDULE);
    }

    @Test
    void elOrden_unDiaTerminadoNoEsFullyBookedAunqueLaCatedraInformeOcupadosSusTurnos() {
        // Los dos turnos de hoy ya empezaron y además están ocupados: lo que manda es que ya pasaron. Mirar los libres
        // antes que los por empezar daría FULLY_BOOKED.
        ProfessionalAvailability disponibilidad = conOcupaciones(
            LUNES,
            MARTES,
            Stream.concat(turnos(LUNES, "08:30", "09:00").stream(), turnos(MARTES, "09:00").stream()).toList(),
            confirmado(LUNES, "08:30"),
            confirmado(LUNES, "09:00")
        );

        assertThat(dia(disponibilidad, LUNES).status()).isEqualTo(DayStatus.DAY_OVER);
    }

    @Test
    void elOrden_unDiaLlenoNoEsNoScheduleAunqueNoTengaTurnosLibres() {
        // Sin turnos libres, la lista de libres está vacía: tomarla en vez de los generados daría NO_SCHEDULE.
        ProfessionalAvailability disponibilidad = conOcupaciones(MARTES, MARTES, turnos(MARTES, "09:00"), confirmado(MARTES, "09:00"));

        assertThat(dia(disponibilidad, MARTES).status()).isEqualTo(DayStatus.FULLY_BOOKED);
    }

    @Test
    void unaSemanaConLosCuatroEstadosTraeTodosLosDiasEnOrdenYLosTurnosOrdenados() {
        LocalDate miercoles = LUNES.plusDays(2);
        List<AppointmentSlot> generados = Stream.of(
            turnos(miercoles, "09:00", "09:30"),
            turnos(MARTES, "10:30", "09:00", "10:00"),
            turnos(LUNES, "08:30", "09:00")
        )
            .flatMap(List::stream)
            .toList();

        ProfessionalAvailability disponibilidad = conOcupaciones(
            LUNES,
            LUNES.plusDays(6),
            generados,
            confirmado(MARTES, "10:00"),
            confirmado(miercoles, "09:00"),
            retenido(miercoles, "09:30")
        );

        assertThat(disponibilidad.days())
            .extracting(DailyAvailability::date, DailyAvailability::status)
            .containsExactly(
                tuple(LUNES, DayStatus.DAY_OVER),
                tuple(MARTES, DayStatus.AVAILABLE),
                tuple(miercoles, DayStatus.FULLY_BOOKED),
                tuple(LUNES.plusDays(3), DayStatus.NO_SCHEDULE),
                tuple(LUNES.plusDays(4), DayStatus.NO_SCHEDULE),
                tuple(LUNES.plusDays(5), DayStatus.NO_SCHEDULE),
                tuple(LUNES.plusDays(6), DayStatus.NO_SCHEDULE)
            );
        assertThat(inicios(dia(disponibilidad, MARTES))).containsExactly("09:00", "10:30");
        assertThat(disponibilidad.zone()).isEqualTo(MENDOZA);
        assertThat(disponibilidad.professional()).isEqualTo(PROFESIONAL);
    }

    // -------------------------------------------------------------------------------------------------------------
    // Los dos pasos: ¿hace falta la cátedra?
    // -------------------------------------------------------------------------------------------------------------

    @Test
    void hayTurnosPorEmpezarSoloSiAlgunoEmpiezaDespuesDeAhora() {
        assertThat(ProfessionalAvailability.hasUpcomingSlots(List.of(), AHORA)).isFalse();
        assertThat(ProfessionalAvailability.hasUpcomingSlots(turnos(LUNES, "09:00", "09:30"), AHORA)).isFalse();
        assertThat(ProfessionalAvailability.hasUpcomingSlots(turnos(LUNES, "09:00", "09:30"), AHORA.minusSeconds(1))).isTrue();
        assertThat(ProfessionalAvailability.hasUpcomingSlots(turnos(MARTES, "08:00"), AHORA)).isTrue();
    }

    @Test
    void sinConsultarLasOcupacionesCadaDiaQuedaNoScheduleODayOver() {
        ProfessionalAvailability disponibilidad = sinOcupaciones(LUNES, MARTES, turnos(LUNES, "08:00", "09:00"));

        assertThat(disponibilidad.days()).extracting(DailyAvailability::status).containsExactly(DayStatus.DAY_OVER, DayStatus.NO_SCHEDULE);
    }

    @Test
    void noSePuedeArmarSinOcupacionesSiQuedaAlgunTurnoPorEmpezar() {
        // Sería ofrecer el turno de mañana sin descontar lo que ocupó la cátedra: un error de programación del caso de uso.
        List<AppointmentSlot> generados = Stream.concat(turnos(LUNES, "08:00").stream(), turnos(MARTES, "09:00").stream()).toList();

        assertThatThrownBy(() -> ProfessionalAvailability.withoutOccupancies(PROFESIONAL, LUNES, MARTES, MENDOZA, generados, AHORA))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("ocupaciones");
    }

    @Test
    void unTurnoFueraDelRangoEsUnErrorDeProgramacion() {
        assertThatThrownBy(() -> conOcupaciones(LUNES, LUNES, turnos(MARTES, "09:00"))).isInstanceOf(IllegalArgumentException.class);
    }

    // -------------------------------------------------------------------------------------------------------------
    // El invariante del día: AVAILABLE si y solo si tiene turnos
    // -------------------------------------------------------------------------------------------------------------

    @Test
    void unDiaAvailableSinTurnosOConOtroEstadoYTurnosNoSePuedeArmar() {
        List<AppointmentSlot> uno = turnos(MARTES, "09:00");

        assertThatThrownBy(() -> new DailyAvailability(MARTES, DayStatus.AVAILABLE, List.of())).isInstanceOf(IllegalArgumentException.class);
        for (DayStatus sinTurnos : List.of(DayStatus.NO_SCHEDULE, DayStatus.DAY_OVER, DayStatus.FULLY_BOOKED)) {
            assertThatThrownBy(() -> new DailyAvailability(MARTES, sinTurnos, uno)).as(sinTurnos.name()).isInstanceOf(IllegalArgumentException.class);
            assertThat(new DailyAvailability(MARTES, sinTurnos, List.of()).slots()).isEmpty();
        }
        assertThat(new DailyAvailability(MARTES, DayStatus.AVAILABLE, uno).slots()).isEqualTo(uno);
    }

    @Test
    void unDiaNoPuedeTenerTurnosDeOtraFecha() {
        assertThatThrownBy(() -> new DailyAvailability(LUNES, DayStatus.AVAILABLE, turnos(MARTES, "09:00"))).isInstanceOf(
            IllegalArgumentException.class
        );
    }

    // -------------------------------------------------------------------------------------------------------------

    private static ProfessionalAvailability conOcupaciones(LocalDate desde, LocalDate hasta, List<AppointmentSlot> generados, Occupancy... ocupadas) {
        return ProfessionalAvailability.of(PROFESIONAL, desde, hasta, MENDOZA, generados, AHORA, ocupaciones(desde, hasta, ocupadas));
    }

    private static ProfessionalAvailability sinOcupaciones(LocalDate desde, LocalDate hasta, List<AppointmentSlot> generados) {
        return ProfessionalAvailability.withoutOccupancies(PROFESIONAL, desde, hasta, MENDOZA, generados, AHORA);
    }

    private static OccupancyReport ocupaciones(LocalDate desde, LocalDate hasta, Occupancy... ocupadas) {
        return new OccupancyReport(202, desde, hasta, List.of(ocupadas));
    }

    private static Occupancy confirmado(LocalDate fecha, String inicio) {
        return new Occupancy(fecha, LocalTime.parse(inicio), OccupancyStatus.CONFIRMED, null);
    }

    private static Occupancy retenido(LocalDate fecha, String inicio) {
        return new Occupancy(fecha, LocalTime.parse(inicio), OccupancyStatus.HELD, Instant.parse("2026-12-14T12:40:00Z"));
    }

    private static DailyAvailability dia(ProfessionalAvailability disponibilidad, LocalDate fecha) {
        return disponibilidad.days().stream().filter(dia -> dia.date().equals(fecha)).findFirst().orElseThrow();
    }

    /** Turnos de 30 minutos que empiezan a esas horas. */
    private static List<AppointmentSlot> turnos(LocalDate fecha, String... inicios) {
        return Arrays.stream(inicios)
            .map(LocalTime::parse)
            .map(hora -> new AppointmentSlot(202, fecha, hora, hora.plusMinutes(30)))
            .toList();
    }

    private static List<String> inicios(DailyAvailability dia) {
        return dia.slots().stream().map(turno -> turno.startTime().toString()).toList();
    }
}
