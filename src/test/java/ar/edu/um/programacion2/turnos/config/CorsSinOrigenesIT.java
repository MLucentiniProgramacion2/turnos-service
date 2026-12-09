package ar.edu.um.programacion2.turnos.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import ar.edu.um.programacion2.turnos.IntegrationTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

/**
 * CORS por la cadena de seguridad real (#21): un preflight de cualquier origen, a un endpoint protegido o a uno público,
 * no recibe {@code Access-Control-Allow-Origin}, así que un navegador no deja leer la respuesta. Se afirma la ausencia del
 * header y no el status: turnos corta el preflight con {@code 200} sin headers de CORS (el filtro de JHipster, sin
 * configuración, en {@code http.cors()}), y eso es un detalle del cableado, no de la decisión.
 */
@AutoConfigureMockMvc
@IntegrationTest
class CorsSinOrigenesIT {

    @Autowired
    private MockMvc mvc;

    @ParameterizedTest
    @CsvSource(
        {
            "/api/account, http://localhost:8100",
            "/api/account, http://example.com",
            "/api/authenticate, http://localhost:8100",
            "/api/authenticate, http://example.com",
            "/api/reservation-processes, http://example.com",
        }
    )
    void unPreflightNoRecibeAccessControlAllowOrigin(String ruta, String origen) throws Exception {
        mvc
            .perform(options(ruta).header(HttpHeaders.ORIGIN, origen).header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
            .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
