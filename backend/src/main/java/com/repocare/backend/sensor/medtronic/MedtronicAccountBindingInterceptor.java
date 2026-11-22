package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Binds every Medtronic request to the account the client started it for.
 *
 * <p>The app sends {@value #EXPECTED_UID_HEADER} with the uid captured when the user's action started. It is compared
 * with the uid of the <em>verified</em> Firebase principal before the controller runs — before request-body binding,
 * any service call, any bridge (CareLink) call and any Firestore read or write. A mismatch means the request carries
 * another account's token than the one the action was meant for (e.g. the user switched accounts while it was in
 * flight), so nothing is done.
 *
 * <p>The header is never used for authorization: the uid every operation acts on still comes only from the verified
 * token. The header can only make a request fail, never grant access to anything.
 */
class MedtronicAccountBindingInterceptor implements HandlerInterceptor {

    static final String EXPECTED_UID_HEADER = "X-RepoCare-Expected-Uid";

    // Firebase uids are at most 128 characters.
    private static final int MAX_UID_LENGTH = 128;

    private static final Logger LOGGER = LoggerFactory.getLogger(MedtronicAccountBindingInterceptor.class);

    private static final Set<Class<?>> MEDTRONIC_CONTROLLERS =
            Set.of(MedtronicController.class, MedtronicManualCompletionController.class);

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method) || !MEDTRONIC_CONTROLLERS.contains(method.getBeanType())
                || CorsUtils.isPreFlightRequest(request)) {
            return true;
        }
        String expected = request.getHeader(EXPECTED_UID_HEADER);
        if (!isWellFormed(expected)) {
            throw MedtronicAccountBindingException.expectedUidRequired();
        }
        String verified = verifiedUid();
        // Fail closed: no verified principal means no match.
        if (verified == null || !verified.equals(expected)) {
            // Neither uid is logged.
            LOGGER.info("Medtronic request rejected: expected account does not match the token ({} {})",
                    request.getMethod(), method.getMethod().getName());
            throw MedtronicAccountBindingException.accountMismatch();
        }
        return true;
    }

    private static String verifiedUid() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedFirebasePrincipal p) {
            return p.uid();
        }
        return null;
    }

    private static boolean isWellFormed(String uid) {
        if (uid == null || uid.isEmpty() || uid.length() > MAX_UID_LENGTH) {
            return false;
        }
        for (int i = 0; i < uid.length(); i++) {
            char c = uid.charAt(i);
            if (c <= 0x20 || c >= 0x7F) {
                return false;
            }
        }
        return true;
    }
}
