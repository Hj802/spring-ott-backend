package com.hj802.ott.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.springframework.mock.web.MockHttpServletResponse;

/** Starts requests on separate threads at the same moment and returns responses in index order. */
public final class Concurrently {
  private Concurrently() {}

  @FunctionalInterface
  public interface IndexedRequest {
    MockHttpServletResponse send(int index) throws Exception;
  }

  public static List<MockHttpServletResponse> run(int count, IndexedRequest request)
      throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(count);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
      for (int i = 0; i < count; i++) {
        int index = i;
        Callable<MockHttpServletResponse> task =
            () -> {
              start.await();
              return request.send(index);
            };
        futures.add(pool.submit(task));
      }
      start.countDown();
      List<MockHttpServletResponse> responses = new ArrayList<>();
      for (Future<MockHttpServletResponse> future : futures) {
        responses.add(future.get());
      }
      return responses;
    } finally {
      pool.shutdownNow();
    }
  }
}
