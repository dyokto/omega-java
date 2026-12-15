package io.github.dyokto.omega.authzen;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;

/**
 * Collects a response body up to a fixed number of bytes. A larger body cancels the exchange and
 * completes with {@link TooLarge}, so an oversized answer is never buffered in full.
 */
final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {

  /** The body went past the bound. Carries what the response headers said. */
  static final class TooLarge extends IOException {
    private static final long serialVersionUID = 1L;

    /** The response status. */
    final int status;

    /** The echoed request id, or null. */
    final String requestId;

    TooLarge(int bytesMax, int status, String requestId) {
      super("response body exceeds " + bytesMax + " bytes");
      this.status = status;
      this.requestId = requestId;
    }
  }

  private final int bytesMax;
  private final HttpResponse.ResponseInfo info;
  private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
  private final CompletableFuture<byte[]> result = new CompletableFuture<>();
  private Flow.Subscription subscription;

  BoundedBody(int bytesMax, HttpResponse.ResponseInfo info) {
    assert bytesMax > 0;
    this.bytesMax = bytesMax;
    this.info = info;
  }

  @Override
  public CompletionStage<byte[]> getBody() {
    return result;
  }

  @Override
  public void onSubscribe(Flow.Subscription subscription) {
    this.subscription = subscription;
    subscription.request(Long.MAX_VALUE);
  }

  @Override
  public void onNext(List<ByteBuffer> items) {
    if (result.isDone()) {
      return;
    }
    for (ByteBuffer item : items) {
      if (buffer.size() + (long) item.remaining() > bytesMax) {
        subscription.cancel();
        String requestId = info.headers().firstValue(AuthZenClient.REQUEST_ID_HEADER).orElse(null);
        result.completeExceptionally(new TooLarge(bytesMax, info.statusCode(), requestId));
        return;
      }
      byte[] bytes = new byte[item.remaining()];
      item.get(bytes);
      buffer.write(bytes, 0, bytes.length);
    }
  }

  @Override
  public void onError(Throwable throwable) {
    result.completeExceptionally(throwable);
  }

  @Override
  public void onComplete() {
    result.complete(buffer.toByteArray());
  }
}
