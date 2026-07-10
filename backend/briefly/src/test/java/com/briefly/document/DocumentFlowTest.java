package com.briefly.document;

import com.briefly.storage.StorageService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * presigned URL 로 MinIO에 실제 바이트를 올린다. Postgres·Redis·MinIO 가 떠 있어야 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DocumentFlowTest {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private StorageService storageService;

    private static String uniqueEmail() {
        return "doc-" + UUID.randomUUID() + "@briefly.test";
    }

    @Test
    void uploadFlowMarksDocumentUploadedWithActualSize() throws Exception {
        String accessToken = signupOwner();
        byte[] content = "hello briefly".getBytes();

        Upload upload = createUpload(accessToken, "meeting.pdf", "application/pdf", content.length);
        assertThat(putToStorage(upload.uploadUrl(), content, "application/pdf")).isEqualTo(200);

        mvc.perform(complete(accessToken, upload.documentId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UPLOADED"))
                .andExpect(jsonPath("$.sizeBytes").value(content.length));
    }

    /** presigned PUT은 크기를 강제하지 못한다. 선언보다 큰 파일을 올려도 PUT 자체는 성공한다. */
    @Test
    void oversizedUploadIsDetectedOnCompleteAndDeleted() throws Exception {
        String accessToken = signupOwner();

        Upload upload = createUpload(accessToken, "huge.bin", "application/octet-stream", 10);
        byte[] oversized = new byte[21 * 1024 * 1024];   // 21MB > 20MB 제한
        assertThat(putToStorage(upload.uploadUrl(), oversized, "application/octet-stream")).isEqualTo(200);

        String storageKey = documentRepository.findById(upload.documentId()).orElseThrow().getStorageKey();
        assertThat(storageService.head(storageKey)).isPresent();   // 확정 전에는 스토리지에 남아 있다

        mvc.perform(complete(accessToken, upload.documentId()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.status").value("FAILED"));

        assertThat(storageService.head(storageKey)).isEmpty();     // 확정 시 지워진다
    }

    @Test
    void completingWithoutUploadingFails() throws Exception {
        String accessToken = signupOwner();
        Upload upload = createUpload(accessToken, "ghost.pdf", "application/pdf", 100);

        mvc.perform(complete(accessToken, upload.documentId()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.status").value("FAILED"));
    }

    @Test
    void declaredSizeOverLimitIsRejectedUpfront() throws Exception {
        String accessToken = signupOwner();

        mvc.perform(post("/api/documents")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"filename":"huge.bin","contentType":"application/octet-stream",
                                 "sizeBytes":%d}""".formatted(21L * 1024 * 1024)))
                .andExpect(status().isContentTooLarge());
    }

    @Test
    void uploadRequiresAuthentication() throws Exception {
        mvc.perform(post("/api/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"filename":"a.pdf","contentType":"application/pdf","sizeBytes":10}"""))
                .andExpect(status().isUnauthorized());
    }

    /** 최대 유출 지점. 남의 팀 문서는 403이 아니라 404다 — 존재조차 알려주지 않는다. */
    @Test
    void documentsAreIsolatedPerTeam() throws Exception {
        String teamAToken = signupOwner();
        Upload teamADocument = createUpload(teamAToken, "secret.pdf", "application/pdf", 10);

        String teamBToken = signupOwner();

        mvc.perform(get("/api/documents/" + teamADocument.documentId())
                        .header("Authorization", "Bearer " + teamBToken))
                .andExpect(status().isNotFound());

        mvc.perform(post("/api/documents/" + teamADocument.documentId() + "/complete")
                        .header("Authorization", "Bearer " + teamBToken))
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/documents").header("Authorization", "Bearer " + teamBToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void listReturnsOnlyOwnTeamDocuments() throws Exception {
        String accessToken = signupOwner();
        createUpload(accessToken, "a.pdf", "application/pdf", 10);
        createUpload(accessToken, "b.pdf", "application/pdf", 10);

        mvc.perform(get("/api/documents").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].filename").value("b.pdf"));   // 최신순
    }

    // --- helpers ---

    private static int putToStorage(String presignedUrl, byte[] body, String contentType) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(presignedUrl))
                .header("Content-Type", contentType)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private Upload createUpload(String accessToken, String filename, String contentType, long sizeBytes)
            throws Exception {
        MvcResult result = mvc.perform(post("/api/documents")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"filename":"%s","contentType":"%s","sizeBytes":%d}"""
                                .formatted(filename, contentType, sizeBytes)))
                .andExpect(status().isCreated())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        return new Upload(((Number) JsonPath.read(body, "$.documentId")).longValue(),
                JsonPath.read(body, "$.uploadUrl"));
    }

    private static org.springframework.test.web.servlet.RequestBuilder complete(String accessToken, long documentId) {
        return post("/api/documents/" + documentId + "/complete")
                .header("Authorization", "Bearer " + accessToken);
    }

    private String signupOwner() throws Exception {
        String email = uniqueEmail();
        mvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123","teamName":"Acme"}""".formatted(email)))
                .andExpect(status().isCreated());

        MvcResult login = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"password123"}""".formatted(email)))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
    }

    private record Upload(long documentId, String uploadUrl) {
    }
}
