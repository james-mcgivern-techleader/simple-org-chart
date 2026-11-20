package com.jm.simpleorgchart.mcp;

import java.io.IOException;
import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.InetAddress;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;

/** Observes actual response headers, including SSE, without buffering bodies or retaining tokens. */
final class McpRecordingHttpClient extends HttpClient {
	private final HttpClient delegate;
	private final List<Exchange> exchanges;

	private McpRecordingHttpClient(HttpClient delegate, List<Exchange> exchanges) {
		this.delegate = delegate;
		this.exchanges = exchanges;
	}

	record Exchange(String method, String path, boolean authorized, String sessionId, String protocolVersion,
			int status, HttpHeaders responseHeaders) { }

	private <T> HttpResponse.BodyHandler<T> observe(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
		return response -> {
			exchanges.add(new Exchange(request.method(), request.uri().getPath(),
					request.headers().allValues("Authorization").equals(List.of("Bearer " + McpHttpTestSupport.TOKEN)),
					request.headers().firstValue("Mcp-Session-Id").orElse(null),
					request.headers().firstValue("MCP-Protocol-Version").orElse(null), response.statusCode(), response.headers()));
			return handler.apply(response);
		};
	}

	@Override public <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) throws IOException, InterruptedException {
		return delegate.send(request, observe(request, handler));
	}
	@Override public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
		return delegate.sendAsync(request, observe(request, handler));
	}
	@Override public <T> CompletableFuture<HttpResponse<T>> sendAsync(HttpRequest request, HttpResponse.BodyHandler<T> handler, HttpResponse.PushPromiseHandler<T> push) {
		return delegate.sendAsync(request, observe(request, handler), push);
	}
	@Override public Optional<CookieHandler> cookieHandler() { return delegate.cookieHandler(); }
	@Override public Optional<Duration> connectTimeout() { return delegate.connectTimeout(); }
	@Override public Redirect followRedirects() { return delegate.followRedirects(); }
	@Override public Optional<ProxySelector> proxy() { return delegate.proxy(); }
	@Override public SSLContext sslContext() { return delegate.sslContext(); }
	@Override public SSLParameters sslParameters() { return delegate.sslParameters(); }
	@Override public Optional<Authenticator> authenticator() { return delegate.authenticator(); }
	@Override public Version version() { return delegate.version(); }
	@Override public Optional<Executor> executor() { return delegate.executor(); }
	@Override public void close() { delegate.close(); }
	@Override public void shutdown() { delegate.shutdown(); }
	@Override public void shutdownNow() { delegate.shutdownNow(); }
	@Override public boolean awaitTermination(Duration duration) throws InterruptedException { return delegate.awaitTermination(duration); }
	@Override public boolean isTerminated() { return delegate.isTerminated(); }

	static final class Builder implements HttpClient.Builder {
		private final HttpClient.Builder delegate = HttpClient.newBuilder();
		private final List<Exchange> exchanges;
		Builder(List<Exchange> exchanges) { this.exchanges = exchanges; }
		@Override public HttpClient build() { return new McpRecordingHttpClient(delegate.build(), exchanges); }
		@Override public Builder cookieHandler(CookieHandler value) { delegate.cookieHandler(value); return this; }
		@Override public Builder connectTimeout(Duration value) { delegate.connectTimeout(value); return this; }
		@Override public Builder sslContext(SSLContext value) { delegate.sslContext(value); return this; }
		@Override public Builder sslParameters(SSLParameters value) { delegate.sslParameters(value); return this; }
		@Override public Builder executor(Executor value) { delegate.executor(value); return this; }
		@Override public Builder followRedirects(Redirect value) { delegate.followRedirects(value); return this; }
		@Override public Builder version(Version value) { delegate.version(value); return this; }
		@Override public Builder priority(int value) { delegate.priority(value); return this; }
		@Override public Builder proxy(ProxySelector value) { delegate.proxy(value); return this; }
		@Override public Builder authenticator(Authenticator value) { delegate.authenticator(value); return this; }
		@Override public Builder localAddress(InetAddress value) { delegate.localAddress(value); return this; }
	}
}
