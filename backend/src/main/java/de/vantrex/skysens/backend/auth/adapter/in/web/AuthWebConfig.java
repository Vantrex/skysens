package de.vantrex.skysens.backend.auth.adapter.in.web;

import de.vantrex.skysens.backend.auth.application.port.in.AuthenticateUseCase;
import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import java.util.List;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Wires the bearer-token check for {@code /api/v1/*} and lets controllers take an {@link AuthenticatedPlayer}
 * parameter:
 * <pre>{@code
 * @GetMapping(ApiPaths.V1 + "/profiles")
 * List<ProfileDto> profiles(AuthenticatedPlayer player) { ... }
 * }</pre>
 */
@Configuration
public class AuthWebConfig implements WebMvcConfigurer {

    @Bean
    FilterRegistrationBean<BearerTokenFilter> bearerTokenFilter(AuthenticateUseCase authentication) {
        FilterRegistrationBean<BearerTokenFilter> registration =
                new FilterRegistrationBean<>(new BearerTokenFilter(authentication));
        registration.addUrlPatterns(ApiPaths.V1 + "/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 100);
        return registration;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new AuthenticatedPlayerResolver());
    }

    private static final class AuthenticatedPlayerResolver implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return AuthenticatedPlayer.class.equals(parameter.getParameterType());
        }

        @Override
        public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
            Object player = webRequest.getAttribute(BearerTokenFilter.REQUEST_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
            if (player == null) {
                // Only possible for a controller outside /api/v1, where the filter doesn't run.
                throw new IllegalStateException("No authenticated player; endpoint is not under " + ApiPaths.V1);
            }
            return player;
        }
    }
}
