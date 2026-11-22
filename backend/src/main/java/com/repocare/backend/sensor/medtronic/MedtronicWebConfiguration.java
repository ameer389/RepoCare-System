package com.repocare.backend.sensor.medtronic;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers the Medtronic account binding for the Medtronic routes only. Nothing else in the API is affected.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "repocare.medtronic", name = "enabled", havingValue = "true")
class MedtronicWebConfiguration implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new MedtronicAccountBindingInterceptor())
                .addPathPatterns(MedtronicController.BASE_PATH, MedtronicController.BASE_PATH + "/**");
    }
}
