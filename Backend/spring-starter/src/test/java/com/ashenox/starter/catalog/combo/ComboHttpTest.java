package com.ashenox.starter.catalog.combo;

import com.ashenox.starter.auth.cookie.AuthCookieService;
import com.ashenox.starter.auth.session.service.AuthSessionService;
import com.ashenox.starter.catalog.combo.repository.ComboRepository;
import com.ashenox.starter.security.jwt.JWTUtil;
import com.ashenox.starter.user.model.Role;
import com.ashenox.starter.user.model.User;
import com.ashenox.starter.user.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ComboHttpTest {
    private static final String PATH = "/api/catalog/combos";
    private static final String VALID = body("Combo de obra", "250.50", """
            ["Pala-1"]
            """);

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private ComboRepository combos;
    @Autowired private UserRepository users;
    @Autowired private AuthSessionService sessions;
    @Autowired private JWTUtil jwt;

    @BeforeEach
    void clearCombos() {
        combos.deleteAllInBatch();
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"SUPER_ADMIN", "ADMIN", "USER"})
    void allowedRolesCanCreateReadEditAndListDrafts(Role role) throws Exception {
        Cookie session = access(role);
        long id = create(session, VALID);

        mvc.perform(get(PATH + "/" + id).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.nombre").value("Combo de obra"))
                .andExpect(jsonPath("$.descripcion").value("Una pala y dos tubos"))
                .andExpect(jsonPath("$.precioReferencia").value(250.50))
                .andExpect(jsonPath("$.skus[0]").value("Pala-1"))
                .andExpect(jsonPath("$.estado").value("DRAFT"));

        long newer = create(session, body("Combo de temporada", "2.00", "[\"Pala-1\"]"));
        edit(session, id, body("  Combo actualizado  ", "735.25", """
                ["  TUBO-Á  ", "TUBO-A", "Pala-1", "Cuatro", "Cinco"]
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Combo actualizado"))
                .andExpect(jsonPath("$.precioReferencia").value(735.25))
                .andExpect(jsonPath("$.estado").value("DRAFT"));

        mvc.perform(get(PATH).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content[0].id").value(newer))
                .andExpect(jsonPath("$.content[1].id").value(id));
        mvc.perform(get(PATH).cookie(session).param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].skus")
                        .value(org.hamcrest.Matchers.contains("TUBO-Á", "TUBO-A", "Pala-1", "Cuatro", "Cinco")));
    }

    @Test
    void rejectsInvalidBodiesWithoutChangingThePersistedDraft() throws Exception {
        Cookie session = access(Role.USER);
        long id = create(session, VALID);
        String[] invalidBodies = {
                body("Sin códigos", "1.00", "[]"),
                body("Seis códigos", "1.00", """
                        ["1", "2", "3", "4", "5", "6"]
                        """),
                body("Códigos repetidos", "1.00", """
                        [" TUBO-Á", "tubo-á "]
                        """),
                body("Código vacío", "1.00", "[\"  \"]"),
                body("Código nulo", "1.00", "[null]"),
                body("Código largo", "1.00", "[\"" + "a".repeat(161) + "\"]"),
                body("Nombre largo".repeat(20), "1.00", "[\"1\"]"),
                body(" ", "1.00", "[\"1\"]"),
                VALID.replace("Una pala y dos tubos", " ".repeat(2)),
                VALID.replace("Una pala y dos tubos", "a".repeat(1001)),
                """
                {"nombre":"Sin datos restantes"}
                """
        };
        for (String invalid : invalidBodies) {
            assertInvalidWrite(session, id, invalid);
        }
        for (String invalidPrice : new String[]{"null", "0", "-1", "0.001", "12345678901234.00"}) {
            assertInvalidWrite(session, id, body("Precio inválido", invalidPrice, "[\"1\"]"));
        }

        mvc.perform(get(PATH + "/" + id).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Combo de obra"))
                .andExpect(jsonPath("$.descripcion").value("Una pala y dos tubos"))
                .andExpect(jsonPath("$.precioReferencia").value(250.50))
                .andExpect(jsonPath("$.skus").value(org.hamcrest.Matchers.contains("Pala-1")));
        mvc.perform(get(PATH).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void reportsMissingIdsAndInvalidPagination() throws Exception {
        Cookie session = access(Role.ADMIN);
        mvc.perform(get(PATH + "/" + Long.MAX_VALUE).cookie(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        edit(session, Long.MAX_VALUE, VALID)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        for (String query : new String[]{"page=-1", "size=0", "size=101"}) {
            mvc.perform(get(PATH + "?" + query).cookie(session))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        mvc.perform(get(PATH).cookie(session).param("page", "invalida"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void rejectsAnonymousRequestsUnauthorizedRolesAndMissingCsrf() throws Exception {
        Cookie session = access(Role.USER);
        long id = create(session, VALID);

        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH + "/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(post(PATH).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(PATH + "/" + id).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/public/combos/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        mvc.perform(get(PATH).with(user("other").roles("OTHER"))).andExpect(status().isForbidden());
        mvc.perform(get(PATH + "/" + id).with(user("other").roles("OTHER"))).andExpect(status().isForbidden());
        mvc.perform(post(PATH).with(user("other").roles("OTHER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isForbidden());
        mvc.perform(put(PATH + "/" + id).with(user("other").roles("OTHER")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isForbidden());

        mvc.perform(post(PATH).cookie(session).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_TOKEN_INVALID"));
        mvc.perform(put(PATH + "/" + id).cookie(session).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_TOKEN_INVALID"));
    }

    private void assertInvalidWrite(Cookie session, long id, String invalid) throws Exception {
        mvc.perform(post(PATH).cookie(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(invalid))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        edit(session, id, invalid)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    private long create(Cookie session, String body) throws Exception {
        String response = mvc.perform(post(PATH).cookie(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.estado").value("DRAFT"))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return mapper.readTree(response).get("id").asLong();
    }

    private ResultActions edit(Cookie session, long id, String body) throws Exception {
        return mvc.perform(put(PATH + "/" + id).cookie(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Cookie access(Role role) {
        User account = users.saveAndFlush(User.builder().email(UUID.randomUUID() + "@example.com")
                .passwordHash("test-hash").role(role).enabled(true).build());
        String sessionId = sessions.createSession(account).session().getId();
        return new Cookie(AuthCookieService.ACCESS_TOKEN, jwt.generateToken(account.getId(), sessionId));
    }

    private static String body(String nombre, String price, String skus) {
        return """
                {"nombre":"%s","descripcion":"Una pala y dos tubos","precioReferencia":%s,"skus":%s}
                """.formatted(nombre, price, skus);
    }
}
