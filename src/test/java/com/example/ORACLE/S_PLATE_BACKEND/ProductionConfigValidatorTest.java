package com.example.ORACLE.S_PLATE_BACKEND;

import com.example.ORACLE.S_PLATE_BACKEND.security.ProductionConfigValidator;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductionConfigValidatorTest {

    @Test
    void rejectsH2DatasourceInProd() {
        ProductionConfigValidator validator = validValidator();
        ReflectionTestUtils.setField(validator, "datasourceUrl", "jdbc:h2:mem:devdb;MODE=PostgreSQL");
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProductionConfig);
        assertTrue(ex.getMessage().contains("H2"));
    }

    @Test
    void rejectsMissingOrShortJwtSecretInProd() {
        ProductionConfigValidator validator = validValidator();
        ReflectionTestUtils.setField(validator, "jwtSecret", "short-secret");
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProductionConfig);
        assertTrue(ex.getMessage().contains("JWT_SECRET"));
    }

    @Test
    void rejectsWildcardCorsInProd() {
        ProductionConfigValidator validator = validValidator();
        ReflectionTestUtils.setField(validator, "corsAllowedOrigins", "*");
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateProductionConfig);
        assertTrue(ex.getMessage().contains("CORS_ALLOWED_ORIGINS"));
    }

    @Test
    void rejectsLocalMediaOrMissingSupabaseCredentialsInProd() {
        ProductionConfigValidator localValidator = validValidator();
        ReflectionTestUtils.setField(localValidator, "mediaProvider", "local");
        assertThrows(IllegalStateException.class, localValidator::validateProductionConfig);

        ProductionConfigValidator missingSupabase = validValidator();
        ReflectionTestUtils.setField(missingSupabase, "supabaseServiceRoleKey", "");
        assertThrows(IllegalStateException.class, missingSupabase::validateProductionConfig);
    }

    @Test
    void acceptsValidHardenedProdConfiguration() {
        ProductionConfigValidator validator = validValidator();
        assertDoesNotThrow(validator::validateProductionConfig);
    }

    private ProductionConfigValidator validValidator() {
        ProductionConfigValidator v = new ProductionConfigValidator();
        ReflectionTestUtils.setField(v, "datasourceUrl", "jdbc:postgresql://db.example.supabase.co:5432/postgres?sslmode=require");
        ReflectionTestUtils.setField(v, "jwtSecret", "a-valid-32-plus-byte-production-jwt-signing-secret");
        ReflectionTestUtils.setField(v, "corsAllowedOrigins", "https://admin.oraclesplate.com");
        ReflectionTestUtils.setField(v, "mediaProvider", "supabase");
        ReflectionTestUtils.setField(v, "supabaseUrl", "https://example.supabase.co");
        ReflectionTestUtils.setField(v, "supabaseServiceRoleKey", "service-role-key-value");
        return v;
    }
}
