package com.ashenox.starter.catalog.combo;

import com.ashenox.starter.auth.cookie.AuthCookieService;
import com.ashenox.starter.catalog.combo.dto.ComboWriteRequest;
import com.ashenox.starter.catalog.combo.image.model.ComboImage;
import com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageRepository;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageStorageOperationRepository;
import com.ashenox.starter.catalog.combo.image.service.ComboImageService;
import com.ashenox.starter.catalog.combo.repository.ComboRepository;
import com.ashenox.starter.catalog.combo.service.ComboService;
import com.ashenox.starter.security.jwt.JWTUtil;
import com.ashenox.starter.user.model.Role;
import io.jsonwebtoken.ExpiredJwtException;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:combopublication;DB_CLOSE_DELAY=-1;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "app.images.cleanup-interval-ms=3600000"
})
class ComboPublicationHttpTest {
    private static final String ADMIN = "/api/catalog/combos";
    private static final String PUBLIC = "/api/public/combos";
    private static final String CDN = "https://test-images.cloudfront.net/";
    private static final String PUBLISH = "{\"publicado\":true}";
    private static final String PAUSE = "{\"publicado\":false}";
    private static final LocalDateTime FIRST = LocalDateTime.of(2025, 1, 1, 0, 0);

    @Autowired private MockMvc mvc;
    @Autowired private ComboService combos;
    @Autowired private ComboRepository comboRepository;
    @Autowired private ComboImageService gallery;
    @Autowired private ComboImageStorageOperationRepository operations;
    @Autowired private JdbcTemplate jdbc;
    @MockitoSpyBean private ComboImageRepository images;
    @MockitoBean private JWTUtil jwt;

    @BeforeEach
    void clearCombos() {
        operations.deleteAllInBatch();
        images.deleteAllInBatch();
        comboRepository.deleteAllInBatch();
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"SUPER_ADMIN", "ADMIN", "USER"})
    void catalogRolesCanPublishAndDelete(Role role) throws Exception {
        long id = draft("Obra");
        photo(id, 1);
        mvc.perform(publication(id, PUBLISH).with(user("staff").roles(role.name())).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.estado").value("PUBLISHED"));
        mvc.perform(get(PUBLIC + "/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.skus").doesNotHaveJsonPath());
        mvc.perform(get(ADMIN + "/" + id).with(user("staff").roles(role.name())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skus[0]").value("PALA"))
                .andExpect(jsonPath("$.skus[1]").value("TUBO"));

        mvc.perform(delete(ADMIN + "/" + id).with(user("staff").roles(role.name())).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get(PUBLIC + "/" + id)).andExpect(status().isNotFound());
        mvc.perform(get(PUBLIC)).andExpect(jsonPath("$.content.length()").value(0));
        mvc.perform(get(ADMIN + "/" + id).with(user("staff").roles(role.name())))
                .andExpect(status().isNotFound());
        mvc.perform(delete(ADMIN + "/" + id).with(user("staff").roles(role.name())).with(csrf()))
                .andExpect(status().isNotFound());
        setPublication(id, PUBLISH).andExpect(status().isNotFound());
    }

    @Test
    void mutationsRequireCatalogRoleAndCsrfAndPublicRoutesAreGetOnly() throws Exception {
        long id = draft("Permisos");
        photo(id, 1);
        mvc.perform(get(ADMIN + "/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(get(ADMIN + "/" + id).with(user("visitor").roles("OTHER")))
                .andExpect(status().isForbidden());
        mvc.perform(publication(id, PUBLISH).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(delete(ADMIN + "/" + id).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(publication(id, PUBLISH).with(user("visitor").roles("OTHER")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete(ADMIN + "/" + id).with(user("visitor").roles("OTHER")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(publication(id, PUBLISH).with(user("staff").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(delete(ADMIN + "/" + id).with(user("staff").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(delete(PUBLIC + "/" + id).with(user("staff").roles("ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(put(PUBLIC).with(user("staff").roles("ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(get(PUBLIC + "/" + id + "/images").with(user("staff").roles("ADMIN")))
                .andExpect(status().isForbidden());
        assertThat(combos.get(id).estado()).isEqualTo(com.ashenox.starter.catalog.combo.model.ComboStatus.DRAFT);
    }

    @Test
    void expiredAccessCookieCanReadThePublicEndpointsButCannotManageCombos() throws Exception {
        long id = published("Visible");
        Cookie expired = new Cookie(AuthCookieService.ACCESS_TOKEN, "expired");
        when(jwt.extractUserId("expired")).thenThrow(mock(ExpiredJwtException.class));

        mvc.perform(get(PUBLIC).cookie(expired)).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id));
        mvc.perform(get(PUBLIC + "/" + id).cookie(expired)).andExpect(status().isOk());
        mvc.perform(publication(id, PAUSE).cookie(expired).with(csrf())).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_EXPIRED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"publicado\":null}", "{\"publicado\":\"true\"}", "{\"publicado\":1}",
            "{\"publicado\":[]}", "{\"publicado\":{}}", "true", "{"})
    void publicationRejectsAnythingExceptABooleanField(String body) throws Exception {
        long id = draft("Validación");
        photo(id, 1);
        setPublication(id, body).andExpect(status().isBadRequest());
        assertThat(publishedAt(id)).isNull();
    }

    @Test
    void draftIsHiddenAndCannotPauseOrPublishWithOnlyAPendingPhoto() throws Exception {
        long id = draft("Oculto");
        photo(id, 0);
        mvc.perform(get(PUBLIC)).andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(0));
        mvc.perform(get(PUBLIC + "/" + id)).andExpect(status().isNotFound());
        setPublication(id, PAUSE).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"));
        setPublication(id, PUBLISH).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"));
        assertThat(publishedAt(id)).isNull();
    }

    @Test
    void editingAndDoublePublicationPreserveOrderWhileReactivationMovesTheComboFirst() throws Exception {
        long first = published("Primero");
        long second = published("Segundo");
        jdbc.update("UPDATE combos SET last_published_at = ? WHERE id = ?", FIRST, first);
        jdbc.update("UPDATE combos SET last_published_at = ? WHERE id = ?", FIRST.plusDays(1), second);
        combos.update(first, new ComboWriteRequest("Editado", "Dos tubos", new BigDecimal("25.50"), List.of("Z", "A")));
        ComboImage newCover = photo(first, 2);
        gallery.setPrimary(first, newCover.getId());
        setPublication(first, PUBLISH).andExpect(status().isOk())
                .andExpect(jsonPath("$.precioReferencia").value(25.50));
        assertThat(publishedAt(first)).isEqualTo(FIRST);
        mvc.perform(get(PUBLIC)).andExpect(jsonPath("$.content[0].id").value(second))
                .andExpect(jsonPath("$.content[1].id").value(first))
                .andExpect(jsonPath("$.content[1].primaryThumbnailUrl").value(CDN + newCover.thumbnailKey()));

        setPublication(first, PAUSE).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PAUSED"));
        setPublication(first, PAUSE).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PAUSED"));
        assertThat(publishedAt(first)).isEqualTo(FIRST);
        mvc.perform(get(PUBLIC)).andExpect(jsonPath("$.content.length()").value(1));
        mvc.perform(get(PUBLIC + "/" + first)).andExpect(status().isNotFound());

        setPublication(first, PUBLISH).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("PUBLISHED"));
        assertThat(publishedAt(first)).isAfter(FIRST.plusDays(1));
        mvc.perform(get(PUBLIC)).andExpect(jsonPath("$.content[0].id").value(first));
        mvc.perform(get(PUBLIC + "/" + first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.skus").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.images[1].id").value(newCover.getId()));
    }

    @Test
    void publicPageQueriesOnlyOneBatchOfCoversAndDetailReturnsOnlyPublishedPhotosInOrder() throws Exception {
        long olderId = published("Bajo");
        long higherId = draft("Alto");
        ComboImage cover = photo(higherId, 1);
        ComboImage another = photo(higherId, 2);
        photo(higherId, 0);
        long third = published("Tercero");
        setPublication(higherId, PUBLISH).andExpect(status().isOk());
        jdbc.update("UPDATE combos SET last_published_at = ?", FIRST);
        jdbc.update("UPDATE combos SET last_published_at = ? WHERE id = ?", FIRST.minusDays(1), third);
        draft("Excluido");
        gallery.reorder(higherId, List.of(another.getId(), cover.getId()));

        clearInvocations(images);
        mvc.perform(get(PUBLIC).param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].id").value(higherId))
                .andExpect(jsonPath("$.content[0].primaryThumbnailUrl").value(CDN + cover.thumbnailKey()))
                .andExpect(jsonPath("$.content[0].descripcion").doesNotExist())
                .andExpect(jsonPath("$.content[0].skus").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.content[0].images").doesNotExist())
                .andExpect(jsonPath("$.content[1].id").value(olderId));
        verify(images).findByComboIdInAndStatusAndPrimaryTrue(List.of(higherId, olderId), ComboImage.Status.PUBLISHED);
        verifyNoMoreInteractions(images);

        mvc.perform(get(PUBLIC).param("page", "1").param("size", "2"))
                .andExpect(jsonPath("$.content[0].id").value(third));
        mvc.perform(get(PUBLIC).param("page", "8")).andExpect(jsonPath("$.content.length()").value(0));
        mvc.perform(get(PUBLIC)).andExpect(jsonPath("$.size").value(20));
        mvc.perform(get(PUBLIC).param("page", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get(PUBLIC).param("size", "0")).andExpect(status().isBadRequest());
        mvc.perform(get(PUBLIC).param("size", "101")).andExpect(status().isBadRequest());

        mvc.perform(get(PUBLIC + "/" + higherId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Alto"))
                .andExpect(jsonPath("$.descripcion").value("Pala y tubo"))
                .andExpect(jsonPath("$.precioReferencia").value(10))
                .andExpect(jsonPath("$.skus").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.estado").doesNotExist())
                .andExpect(jsonPath("$.images.length()").value(2))
                .andExpect(jsonPath("$.images[0].position").value(1))
                .andExpect(jsonPath("$.images[0].detailUrl").value(CDN + another.detailKey()))
                .andExpect(jsonPath("$.images[1].primary").value(true))
                .andExpect(jsonPath("$.images[1].thumbnailUrl").value(CDN + cover.thumbnailKey()));
    }

    private long draft(String nombre) {
        return combos.create(new ComboWriteRequest(nombre, "Pala y tubo", BigDecimal.TEN, List.of("PALA", "TUBO"))).id();
    }

    private long published(String nombre) {
        long id = draft(nombre);
        photo(id, 1);
        combos.setPublication(id, true);
        assertThat(publishedAt(id)).isNotNull();
        return id;
    }

    private ComboImage photo(long comboId, int position) {
        ComboImage image = images.saveAndFlush(new ComboImage(comboId));
        LocalDateTime deadline = LocalDateTime.now().plusHours(1);
        var operation = new ComboImageStorageOperation(image, deadline);
        if (position > 0) {
            image.publish(position);
            images.saveAndFlush(image);
            operation.writesCompleted(false, deadline);
            operation.publish();
        }
        operations.saveAndFlush(operation);
        return image;
    }

    private LocalDateTime publishedAt(long id) {
        return comboRepository.findById(id).orElseThrow().getLastPublishedAt();
    }

    private ResultActions setPublication(long id, String body) throws Exception {
        return mvc.perform(publication(id, body).with(user("staff").roles("USER")).with(csrf()));
    }

    private static MockHttpServletRequestBuilder publication(long id, String body) {
        return put(ADMIN + "/" + id + "/publication").contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
