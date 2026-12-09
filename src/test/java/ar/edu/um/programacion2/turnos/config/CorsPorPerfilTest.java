package ar.edu.um.programacion2.turnos.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tech.jhipster.config.JHipsterProperties;

/**
 * CORS: ningún origen permitido en ningún perfil (#21). El único cliente es la app Android, que no es un navegador y no
 * usa CORS.
 * <p>
 * Los tests de integración corren con el perfil de test, así que no verían un origen que se agregue en {@code dev} o en
 * {@code prod}. Acá se carga la configuración de cada perfil tal como está en {@code src/main/resources/config}, se arma
 * con ella el filtro de {@link WebConfigurer} y se manda un preflight. Se cargan los archivos de los perfiles y no el
 * {@code application.yml} principal, porque importa el {@code .env} del directorio de trabajo; ese se revisa leyendo el
 * YAML, sin procesar el {@code import}.
 */
class CorsPorPerfilTest {

    private static final String CONFIG = "src/main/resources/config/";

    @ParameterizedTest
    @ValueSource(strings = { "application-dev.yml", "application-prod.yml" })
    void ningunPerfilPermiteOrigenes(String archivo) {
        runnerCon(archivo).run(context -> {
            assertThat(context).hasNotFailed();
            JHipsterProperties properties = context.getBean(JHipsterProperties.class);
            assertThat(properties.getCors().getAllowedOrigins()).isNullOrEmpty();
            assertThat(properties.getCors().getAllowedOriginPatterns()).isNullOrEmpty();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "application-dev.yml", "application-prod.yml" })
    void unPreflightNoRecibeAccessControlAllowOriginEnNingunPerfil(String archivo) {
        runnerCon(archivo).run(context -> {
            MockMvc mvc = MockMvcBuilders.standaloneSetup(new WebConfigurerTestController())
                .addFilters(new WebConfigurer(context.getEnvironment(), context.getBean(JHipsterProperties.class)).corsFilter())
                .build();
            for (String origen : List.of("http://localhost:8100", "https://localhost:8100", "http://example.com")) {
                mvc
                    .perform(
                        options("/api/test-cors").header(HttpHeaders.ORIGIN, origen).header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                    )
                    .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
            }
        });
    }

    @Test
    void elApplicationYmlPrincipalNoConfiguraCors() throws IOException {
        List<PropertySource<?>> documentos = new YamlPropertySourceLoader().load(
            "application.yml",
            new FileSystemResource(CONFIG + "application.yml")
        );

        assertThat(documentos).isNotEmpty();
        for (PropertySource<?> documento : documentos) {
            assertThat(((EnumerablePropertySource<?>) documento).getPropertyNames()).noneMatch(nombre -> nombre.startsWith("jhipster.cors"));
        }
    }

    /** Solo el archivo del perfil (sin el {@code application.yml} principal) y una clave de firma de mentira para su placeholder. */
    private static ApplicationContextRunner runnerCon(String archivo) {
        return new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withPropertyValues("spring.config.location=file:" + CONFIG + archivo, "JWT_BASE64_SECRET=no-se-usa")
            .withUserConfiguration(PropiedadesDeJHipster.class);
    }

    @EnableConfigurationProperties(JHipsterProperties.class)
    static class PropiedadesDeJHipster {}
}
