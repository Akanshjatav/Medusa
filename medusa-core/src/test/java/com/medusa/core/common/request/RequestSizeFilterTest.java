package com.medusa.core.common.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.core.common.exception.ApiException;
import com.medusa.core.common.exception.RequestTooLargeException;
import jakarta.servlet.ServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;
import org.springframework.web.servlet.HandlerExceptionResolver;

class RequestSizeFilterTest {

    private final List<Exception> answered = new ArrayList<>();
    private final HandlerExceptionResolver errors = (request, response, handler, exception) -> {
        answered.add(exception);
        return null;
    };
    private final RequestSizeFilter filter =
            new RequestSizeFilter(new RequestSizeLimits(DataSize.ofBytes(10), DataSize.ofBytes(100)), errors);

    @Test
    void refusesADeclaredLengthOverTheLimitWithoutReadingIt() throws Exception {
        AtomicReference<ServletRequest> passed = new AtomicReference<>();
        filter.doFilter(request("/api/v1/sales/orders", new byte[11]), new MockHttpServletResponse(),
                (request, response) -> passed.set(request));

        assertThat(passed).hasNullValue();
        assertThat(answered).singleElement().isInstanceOfSatisfying(ApiException.class, refusal -> {
            assertThat(refusal.getStatus()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
            assertThat(refusal.getCode()).isEqualTo("REQUEST_TOO_LARGE");
        });
    }

    @Test
    void countsABodyWithoutADeclaredLengthWhileItIsRead() throws Exception {
        AtomicReference<ServletRequest> passed = new AtomicReference<>();
        MockHttpServletRequest unknownLength = new MockHttpServletRequest("POST", "/api/v1/sales/orders") {
            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };
        unknownLength.setContent(new byte[11]);

        filter.doFilter(unknownLength, new MockHttpServletResponse(), (inner, response) -> passed.set(inner));

        byte[] buffer = new byte[8];
        assertThat(passed.get().getInputStream().read(buffer)).isEqualTo(8);
        assertThatThrownBy(() -> passed.get().getInputStream().read(buffer))
                .isInstanceOf(RequestTooLargeException.class);
        assertThat(answered).isEmpty();
    }

    @Test
    void letsAConfigurationPackageBeLarger() throws Exception {
        AtomicReference<ServletRequest> passed = new AtomicReference<>();
        filter.doFilter(request("/api/v1/platform/configuration-transfer/import", new byte[50]),
                new MockHttpServletResponse(), (request, response) -> passed.set(request));

        assertThat(passed.get().getInputStream().readAllBytes()).hasSize(50);
        assertThat(answered).isEmpty();
    }

    private static MockHttpServletRequest request(String path, byte[] body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setContent(body);
        return request;
    }
}
