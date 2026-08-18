package com.repocare.backend;

import com.repocare.backend.security.FirebaseTokenVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@ActiveProfiles("test")
class RepoCareBackendApplicationTests {

    @MockitoBean
    private FirebaseTokenVerifier tokenVerifier;

    @Test
    void contextLoads() {
    }
}
