package com.clearledger;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
    name = "clearledger.worker-enabled",
    havingValue = "true",
    matchIfMissing = true)
@Component
class Worker {
  final Ledger ledger;

  Worker(Ledger ledger) {
    this.ledger = ledger;
  }

  @Scheduled(fixedDelayString = "${clearledger.worker-delay:2000}")
  void tick() {
    String id = ledger.claim();
    if (id == null) return;
    try {
      ledger.process(id);
    } catch (RuntimeException failure) {
      ledger.fail(id);
    }
  }
}
