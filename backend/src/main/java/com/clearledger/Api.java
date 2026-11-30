package com.clearledger;

import jakarta.persistence.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
class Api {
  final Ledger ledger;

  Api(Ledger ledger) {
    this.ledger = ledger;
  }

  @GetMapping("/csrf")
  Map<String, String> csrf(CsrfToken token) {
    return Map.of("token", token.getToken(), "headerName", token.getHeaderName());
  }

  @GetMapping("/me")
  Map<String, Object> me(Authentication user) {
    return Map.of(
        "username",
        user.getName(),
        "roles",
        user.getAuthorities().stream().map(a -> a.getAuthority().replace("ROLE_", "")).toList());
  }

  @GetMapping("/workspace")
  Ledger.Workspace workspace() {
    return ledger.workspace();
  }

  @PostMapping("/imports/{kind}")
  @PreAuthorize("hasAnyRole('ANALYST','SUPERVISOR')")
  Object upload(Authentication user, @PathVariable String kind, @RequestParam MultipartFile file)
      throws java.io.IOException {
    return ledger.importCsv(
        user.getName(),
        kind,
        file.getOriginalFilename() == null ? "upload.csv" : file.getOriginalFilename(),
        file.getBytes());
  }

  @PostMapping("/proposals")
  @PreAuthorize("hasAnyRole('ANALYST','SUPERVISOR')")
  Object propose(Authentication user, @RequestBody @jakarta.validation.Valid Ledger.Propose body) {
    return Map.of("id", ledger.propose(user.getName(), body));
  }

  @PostMapping("/proposals/{id}/approve")
  @PreAuthorize("hasRole('SUPERVISOR')")
  void approve(
      Authentication user,
      @PathVariable String id,
      @RequestBody @jakarta.validation.Valid Ledger.Review body) {
    ledger.review(user.getName(), id, body, true);
  }

  @PostMapping("/proposals/{id}/reject")
  @PreAuthorize("hasRole('SUPERVISOR')")
  void reject(
      Authentication user,
      @PathVariable String id,
      @RequestBody @jakarta.validation.Valid Ledger.Review body) {
    ledger.review(user.getName(), id, body, false);
  }

  @PostMapping("/runs")
  @PreAuthorize("hasAnyRole('ANALYST','SUPERVISOR')")
  Object run(Authentication user, @RequestBody @jakarta.validation.Valid Ledger.RunRequest body) {
    return Map.of("id", ledger.requestRun(user.getName(), body));
  }
}

@RestControllerAdvice
class Errors {
  @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> fields(
      org.springframework.web.bind.MethodArgumentNotValidException e) {
    var f = e.getBindingResult().getFieldErrors().getFirst();
    return problem(422, "Validation failed", f.getField() + ": " + f.getDefaultMessage());
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<ProblemDetail> invalid(IllegalArgumentException e) {
    return problem(422, "Validation failed", e.getMessage());
  }

  @ExceptionHandler(NoSuchElementException.class)
  ResponseEntity<ProblemDetail> missing() {
    return problem(404, "Not found", "Record not found");
  }

  @ExceptionHandler({
    Ledger.Conflict.class,
    OptimisticLockException.class,
    org.springframework.dao.DataIntegrityViolationException.class,
    org.springframework.dao.CannotAcquireLockException.class
  })
  ResponseEntity<ProblemDetail> conflict(Exception e) {
    return problem(
        409,
        "Conflict",
        e instanceof Ledger.Conflict
            ? e.getMessage()
            : "A conflicting update occurred. Reload and try again.");
  }

  @ExceptionHandler({
    org.springframework.http.converter.HttpMessageNotReadableException.class,
    org.springframework.web.multipart.MaxUploadSizeExceededException.class,
    org.springframework.web.bind.MissingServletRequestParameterException.class
  })
  ResponseEntity<ProblemDetail> malformed(Exception e) {
    return problem(400, "Invalid request", "Check the request fields and 1 MiB upload limit.");
  }

  private ResponseEntity<ProblemDetail> problem(int code, String title, String detail) {
    var p = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(code), detail);
    p.setTitle(title);
    return ResponseEntity.status(code).body(p);
  }
}
