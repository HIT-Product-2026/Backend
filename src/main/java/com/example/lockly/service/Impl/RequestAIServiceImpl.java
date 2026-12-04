package com.example.lockly.service.Impl;

import com.example.lockly.domain.dto.response.NsfwResponse;
import com.example.lockly.exception.retryException.AIServiceException;
import com.example.lockly.service.RequestAIService;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class RequestAIServiceImpl implements RequestAIService {

    private static final String BASE_URL = "http://lockly-ai:8000";

    private static final String NSFW_API = BASE_URL + "/nsfw/detect";
    private static final String FACE_DETECT_API = BASE_URL + "/face/detect";

    private final RestTemplate restTemplate;

    private HttpEntity<MultiValueMap<String, Object>> buildMultipartRequest(
            MultipartFile file
    ) {

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        body.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return file.getOriginalFilename();
            }
        });

        return new HttpEntity<>(body, headers);
    }

    // Errors propagate so the circuit breaker can count them.
    @Override
    @CircuitBreaker(
            name = "aiService",
            fallbackMethod = "detectNsfwFallback"
    )
    public Boolean detectNsfw(MultipartFile file) {

        ResponseEntity<NsfwResponse> response =
                restTemplate.postForEntity(
                        NSFW_API,
                        buildMultipartRequest(file),
                        NsfwResponse.class
                );

        NsfwResponse body = response.getBody();

        if (body == null || body.nsfw() == null) {
            throw new IllegalStateException("Empty NSFW response");
        }

        log.info(
                "NSFW detect result={}, score={}",
                body.nsfw(),
                body.score()
        );

        return body.nsfw();
    }

    @Override
    @CircuitBreaker(
            name = "aiService",
            fallbackMethod = "detectFacesFallback"
    )
    public List<List<Float>> detectFaces(MultipartFile file) {

        ResponseEntity<List<List<Float>>> response =
                restTemplate.exchange(
                        FACE_DETECT_API,
                        HttpMethod.POST,
                        buildMultipartRequest(file),
                        new ParameterizedTypeReference<>() {}
                );

        List<List<Float>> body = response.getBody();

        return body != null ? body : Collections.emptyList();
    }

    // Moderation fails closed: the post stays PROCESSING and the message is retried.
    public Boolean detectNsfwFallback(
            MultipartFile file,
            Exception ex
    ) {
        log.warn("NSFW detect failed: {}", ex.toString());
        throw new AIServiceException("AI service unavailable", ex);
    }

    // Face tagging is optional, so a failure means no faces found.
    public List<List<Float>> detectFacesFallback(
            MultipartFile file,
            Exception ex
    ) {
        log.warn("Face detect failed: {}", ex.toString());
        return Collections.emptyList();
    }
}
