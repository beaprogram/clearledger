package com.clearledger;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

final class Entities {
  @MappedSuperclass
  abstract static class Base {
    @Id
    @Column(length = 36)
    String id = UUID.randomUUID().toString();
  }

  @Entity(name = "Invoice")
  @Table(name = "invoices")
  static class Invoice extends Base {
    @Column(nullable = false, unique = true, length = 80)
    String reference;

    @Column(nullable = false, length = 120)
    String customer;

    @Column(nullable = false, length = 3)
    String currency;

    @Column(nullable = false, precision = 19, scale = 2)
    BigDecimal amount;

    @Column(nullable = false, precision = 19, scale = 2)
    BigDecimal allocated = BigDecimal.ZERO;

    @Version long version;

    BigDecimal remaining() {
      return amount.subtract(allocated);
    }
  }

  @Entity(name = "Payment")
  @Table(name = "payments")
  static class Payment extends Base {
    @Column(nullable = false, unique = true, length = 80)
    String reference;

    @Column(nullable = false, length = 80)
    String invoiceReference;

    @Column(nullable = false, length = 3)
    String currency;

    @Column(nullable = false, precision = 19, scale = 2)
    BigDecimal amount;

    @Column(nullable = false, precision = 19, scale = 2)
    BigDecimal allocated = BigDecimal.ZERO;

    @Version long version;

    BigDecimal remaining() {
      return amount.subtract(allocated);
    }
  }

  @Entity(name = "Batch")
  @Table(
      name = "import_batches",
      uniqueConstraints = @UniqueConstraint(columnNames = {"kind", "digest"}))
  static class Batch extends Base {
    @Column(nullable = false, length = 16)
    String kind;

    @Column(nullable = false, length = 64)
    String digest;

    @Column(nullable = false, length = 160)
    String filename;

    int rowCount;

    @Column(nullable = false, length = 40)
    String importedBy;

    @Column(nullable = false)
    Instant createdAt = Instant.now();
  }

  @Entity(name = "Proposal")
  @Table(name = "proposals")
  static class Proposal extends Base {
    @Column(nullable = false, length = 36)
    String paymentId;

    @Column(nullable = false, length = 40)
    String proposedBy;

    @Column(length = 40)
    String reviewedBy;

    @Column(nullable = false, length = 20)
    String status = "PENDING";

    @Column(nullable = false, length = 1000)
    String reason;

    @Column(length = 1000)
    String reviewNote;

    @Column(nullable = false)
    Instant createdAt = Instant.now();

    Instant reviewedAt;
    @Version long version;
  }

  @Entity(name = "Allocation")
  @Table(
      name = "allocations",
      uniqueConstraints = @UniqueConstraint(columnNames = {"proposalId", "invoiceId"}))
  static class Allocation extends Base {
    @Column(nullable = false, length = 36)
    String proposalId;

    @Column(nullable = false, length = 36)
    String invoiceId;

    @Column(nullable = false, precision = 19, scale = 2)
    BigDecimal amount;
  }

  @Entity(name = "Audit")
  @Table(name = "audit_events")
  static class Audit extends Base {
    @Column(nullable = false, length = 40)
    String actor;

    @Column(nullable = false, length = 40)
    String action;

    @Column(nullable = false, length = 36)
    String subject;

    @Column(nullable = false, length = 2000)
    String detail;

    @Column(nullable = false)
    Instant createdAt = Instant.now();
  }

  @Entity(name = "Run")
  @Table(name = "reconciliation_runs")
  static class Run extends Base {
    @Column(nullable = false, length = 12)
    String ruleVersion;

    @Column(nullable = false, length = 16)
    String status = "PENDING";

    @Column(nullable = false, length = 40)
    String requestedBy;

    @Lob
    @Column(nullable = false)
    String snapshot;

    @Column(nullable = false)
    Instant createdAt = Instant.now();

    Instant leaseUntil;
    int attempts;

    @Column(nullable = false)
    boolean pauseOnce;

    @Column(length = 36)
    String replayOf;

    @Column(length = 500)
    String failure;

    @Version long version;
  }

  @Entity(name = "MatchResult")
  @Table(
      name = "match_results",
      uniqueConstraints = @UniqueConstraint(columnNames = {"runId", "paymentId"}))
  static class MatchResult extends Base {
    @Column(nullable = false, length = 36)
    String runId;

    @Column(nullable = false, length = 36)
    String paymentId;

    @Column(nullable = false, length = 20)
    String outcome;

    @Column(nullable = false, length = 1000)
    String explanation;

    @Lob
    @Column(nullable = false)
    String candidates;
  }
}
