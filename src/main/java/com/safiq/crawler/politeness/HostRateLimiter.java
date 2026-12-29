package com.safiq.crawler.politeness;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

public class HostRateLimiter {

  private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, Long> lastRequestAt = new ConcurrentHashMap<>();

  public void acquire(String host, long minDelayMs) throws InterruptedException {
    if (minDelayMs <= 0) {
      return;
    }
    ReentrantLock lock = locks.computeIfAbsent(host, h -> new ReentrantLock());
    lock.lock();
    try {
      long now = System.currentTimeMillis();
      Long last = lastRequestAt.get(host);
      if (last != null) {
        long waitMs = minDelayMs - (now - last);
        if (waitMs > 0) {
          Thread.sleep(waitMs);
        }
      }
      lastRequestAt.put(host, System.currentTimeMillis());
    } finally {
      lock.unlock();
    }
  }
}
