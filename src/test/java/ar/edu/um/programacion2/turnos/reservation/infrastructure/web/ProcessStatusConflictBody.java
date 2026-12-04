package ar.edu.um.programacion2.turnos.reservation.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Pattern;

/**
 * El cuerpo de un {@code 409} que informa el estado del proceso ({@code RESERVATION_PROCESS_CLOSED} y
 * {@code RESERVATION_NOT_CANCELLABLE}), mirado <strong>en el texto crudo</strong> de la respuesta.
 * <p>
 * {@code status} es del formato {@code problem+json}: el código HTTP, un número. Si el estado del proceso también se
 * llamara {@code status}, el JSON tendría dos claves con el mismo nombre, y qué hace un parser con eso no está definido:
 * {@code jsonPath} se queda con la última y el test pasaría igual. Por eso se cuenta en el texto.
 */
final class ProcessStatusConflictBody {

    /** {@code "status"} como clave: entre comillas y seguida de {@code :}. No cuenta {@code "processStatus"} ni la palabra suelta. */
    private static final Pattern STATUS_KEY = Pattern.compile("\"status\"\\s*:");

    private ProcessStatusConflictBody() {}

    static void assertHasSingleStatusAndProcessStatus(String body, String processStatus) {
        assertThat(STATUS_KEY.matcher(body).results().count()).as("claves \"status\" en %s", body).isEqualTo(1);
        assertThat(body).containsPattern("\"status\"\\s*:\\s*409\\s*[,}]");
        assertThat(body).containsPattern("\"processStatus\"\\s*:\\s*\"" + processStatus + "\"");
    }
}
