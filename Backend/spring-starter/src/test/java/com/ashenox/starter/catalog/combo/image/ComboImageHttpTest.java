package com.ashenox.starter.catalog.combo.image;

import com.ashenox.starter.auth.cookie.AuthCookieService;
import com.ashenox.starter.auth.session.service.AuthSessionService;
import com.ashenox.starter.catalog.combo.dto.ComboWriteRequest;
import com.ashenox.starter.catalog.combo.service.ComboService;
import com.ashenox.starter.catalog.product.image.storage.S3ImageStorage;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:comboimagehttp;DB_CLOSE_DELAY=-1;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "app.images.cleanup-interval-ms=3600000"
})
class ComboImageHttpTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private ComboService combos;
    @Autowired private UserRepository users;
    @Autowired private AuthSessionService sessions;
    @Autowired private JWTUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private S3ImageStorage storage;

    private Long comboId;
    private MockMultipartFile png;

    @BeforeEach
    void prepareGallery() throws Exception {
        comboId = createCombo();
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", bytes);
        png = new MockMultipartFile("file", "combo.png", "image/png", bytes.toByteArray());
    }

    @ParameterizedTest
    @EnumSource(Role.class)
    void allowedRolesManageGalleryAndPromoteFirstRemainingImage(Role role) throws Exception {
        Cookie session = access(role);
        String path = gallery(comboId);
        mvc.perform(get(path).cookie(session)).andExpect(status().isOk()).andExpect(content().json("[]"));

        var first = upload(session, comboId).andExpect(status().isCreated())
                .andExpect(jsonPath("$.position").value(1))
                .andExpect(jsonPath("$.primary").value(true))
                .andExpect(jsonPath("$.thumbnailUrl").value(containsString("/combos/" + comboId + "/images/")))
                .andExpect(jsonPath("$.detailUrl").value(containsString("/detail.webp")));
        long firstId = imageId(first);
        long secondId = imageId(upload(session, comboId).andExpect(status().isCreated())
                .andExpect(jsonPath("$.primary").value(false)));
        long thirdId = imageId(upload(session, comboId).andExpect(status().isCreated()));
        mvc.perform(put(path + "/" + firstId + "/primary").cookie(session).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.primary").value(true));
        mvc.perform(put(path + "/" + secondId + "/primary").cookie(session).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.primary").value(true));

        order(session, List.of(thirdId, secondId, firstId)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(thirdId))
                .andExpect(jsonPath("$[0].primary").value(false))
                .andExpect(jsonPath("$[1].primary").value(true));
        mvc.perform(delete(path + "/" + secondId).cookie(session).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get(path).cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(thirdId))
                .andExpect(jsonPath("$[0].position").value(1))
                .andExpect(jsonPath("$[0].primary").value(true))
                .andExpect(jsonPath("$[1].position").value(2));
    }

    @Test
    void rejectsInvalidFilesAndInvalidOrForeignImageIds() throws Exception {
        Cookie session = access(Role.USER);
        String path = gallery(comboId);
        var invalid = new MockMultipartFile("file", "invalid.png", "image/png", new byte[]{1, 2});
        mvc.perform(multipart(path).file(invalid).cookie(session).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(multipart(path).cookie(session).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        long firstId = imageId(upload(session, comboId).andExpect(status().isCreated()));
        long secondId = imageId(upload(session, comboId).andExpect(status().isCreated()));
        long foreignId = imageId(upload(session, createCombo()).andExpect(status().isCreated()));
        for (List<Long> invalidOrder : List.of(List.of(firstId, firstId), List.of(firstId, foreignId), List.of(firstId))) {
            order(session, invalidOrder).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        mvc.perform(put(path + "/order").cookie(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"imageIds\":[null]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(put(path + "/" + foreignId + "/primary").cookie(session).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mvc.perform(delete(path + "/" + foreignId).cookie(session).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(get(gallery(Long.MAX_VALUE)).cookie(session)).andExpect(status().isNotFound());
        upload(session, Long.MAX_VALUE).andExpect(status().isNotFound());
        mvc.perform(get(path).cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(firstId)).andExpect(jsonPath("$[1].id").value(secondId));
    }

    @Test
    void rejectsSixthUploadAndProtectsLastImageOfPublishedCombo() throws Exception {
        Cookie session = access(Role.ADMIN);
        String path = gallery(comboId);
        long firstId = imageId(upload(session, comboId).andExpect(status().isCreated()));
        jdbc.update("UPDATE combos SET estado = 'PUBLISHED', last_published_at = CURRENT_TIMESTAMP WHERE id = ?", comboId);
        mvc.perform(delete(path + "/" + firstId).cookie(session).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"));
        for (int index = 0; index < 4; index++) {
            upload(session, comboId).andExpect(status().isCreated());
        }
        upload(session, comboId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"));
        mvc.perform(delete(path + "/" + firstId).cookie(session).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(path).cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4)).andExpect(jsonPath("$[0].primary").value(true));
    }

    @Test
    void reportsStorageFailureWithoutExposingThePendingImage() throws Exception {
        Cookie session = access(Role.USER);
        when(storage.putAndReportUncertainty(anyString(), any(byte[].class)))
                .thenThrow(new IllegalStateException("S3 unavailable"));
        upload(session, comboId).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("IMAGE_STORAGE_UNAVAILABLE"));
        mvc.perform(get(gallery(comboId)).cookie(session)).andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void requiresAuthenticationRoleAndCsrf() throws Exception {
        String path = gallery(comboId);
        Cookie session = access(Role.USER);
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(multipart(path).file(png).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(get(path).with(user("other").roles("OTHER"))).andExpect(status().isForbidden());
        mvc.perform(delete(path + "/1").with(user("other").roles("OTHER")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(multipart(path).file(png).cookie(session)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_TOKEN_INVALID"));
        mvc.perform(put(path + "/1/primary").cookie(session)).andExpect(status().isForbidden());
        mvc.perform(put(path + "/order").cookie(session)).andExpect(status().isForbidden());
        mvc.perform(delete(path + "/1").cookie(session)).andExpect(status().isForbidden());
    }

    private long createCombo() {
        return combos.create(new ComboWriteRequest("Combo de obra", "Pala y tubos", BigDecimal.TEN, List.of("OBRA"))).id();
    }

    private ResultActions upload(Cookie session, long id) throws Exception {
        return mvc.perform(multipart(gallery(id)).file(png).cookie(session).with(csrf()));
    }

    private ResultActions order(Cookie session, List<Long> ids) throws Exception {
        return mvc.perform(put(gallery(comboId) + "/order").cookie(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(java.util.Map.of("imageIds", ids))));
    }

    private long imageId(ResultActions response) throws Exception {
        return mapper.readTree(response.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private Cookie access(Role role) {
        User account = users.saveAndFlush(User.builder().email(UUID.randomUUID() + "@example.com")
                .passwordHash("test-hash").role(role).enabled(true).build());
        String sessionId = sessions.createSession(account).session().getId();
        return new Cookie(AuthCookieService.ACCESS_TOKEN, jwt.generateToken(account.getId(), sessionId));
    }

    private static String gallery(long id) {
        return "/api/catalog/combos/" + id + "/images";
    }
}
