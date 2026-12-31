package io.ebean.test.config;

import io.ebean.test.config.platform.PlatformAutoConfig;
import io.ebeaninternal.api.DbOffline;

import java.util.concurrent.locks.ReentrantLock;

class RunOnceMarker {

  private final ReentrantLock lock = new ReentrantLock();
  private boolean hasRun;

  void configure(PlatformAutoConfig platform) {
    if (DbOffline.isSet()) {
      return;
    }
    // A second configuration must wait until the first has started the test containers.
    lock.lock();
    try {
      platform.run(this::firstRun);
    } finally {
      lock.unlock();
    }
  }

  private boolean firstRun() {
    boolean first = !hasRun;
    hasRun = true;
    return first;
  }
}
