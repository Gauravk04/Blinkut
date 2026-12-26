package com.blinkut.common.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/** Enforces {@link RequiresPermission}. An endpoint that declares nothing is refused. */
class PermissionInterceptor implements HandlerInterceptor {
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // Only our own APIs; framework endpoints such as health are secured by the filter chain.
        if (!(handler instanceof HandlerMethod method)
                || !AnnotatedElementUtils.hasAnnotation(method.getBeanType(), RestController.class)
                || method.hasMethodAnnotation(PublicEndpoint.class)) {
            return true;
        }
        RequiresPermission required = method.getMethodAnnotation(RequiresPermission.class);
        if (required == null || !callerHas(required.value())) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        return true;
    }

    private static boolean callerHas(Permission permission) {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt)) {
            return false;
        }
        List<String> roles = jwt.getToken().getClaimAsStringList(Role.CLAIM);
        if (roles == null) {
            return false;
        }
        try {
            return roles.stream().map(Role::valueOf).anyMatch(permission::isGrantedTo);
        } catch (IllegalArgumentException e) {
            return false; // a role this version does not know
        }
    }
}
