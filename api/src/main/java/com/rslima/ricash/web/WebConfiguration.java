package com.rslima.ricash.web;

import com.rslima.ricash.configuration.JwtClaimProperties;
import com.rslima.ricash.users.LegacyUserLinker;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebConfiguration implements WebMvcConfigurer {

    private final LegacyUserLinker legacyUserLinker;
    private final AuthenticatedUser authenticatedUser;
    private final JwtClaimProperties jwtClaimProperties;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new LegacyUserLinkInterceptor(legacyUserLinker, authenticatedUser, jwtClaimProperties));
    }
}
