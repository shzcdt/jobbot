package io.github.shzcdt.jobbot.api;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.OrderStatus;
import io.github.shzcdt.jobbot.service.OrderLifecycleService;
import io.github.shzcdt.jobbot.service.OrderQueryService;
import io.github.shzcdt.jobbot.service.OrderService;
import io.github.shzcdt.jobbot.service.ReviewService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.net.URI;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@org.springframework.context.annotation.Profile("!notifications")
@RequestMapping("/api/v1/orders")
class OrderController {

    private final ApiActor actors;
    private final OrderService orders;
    private final OrderQueryService queries;
    private final OrderLifecycleService lifecycle;
    private final ReviewService reviews;

    OrderController(ApiActor actors, OrderService orders, OrderQueryService queries,
                    OrderLifecycleService lifecycle, ReviewService reviews) {
        this.actors = actors;
        this.orders = orders;
        this.queries = queries;
        this.lifecycle = lifecycle;
        this.reviews = reviews;
    }

    @GetMapping
    @Operation(summary = "List marketplace orders visible in the selected view")
    OrderPage list(Principal principal, @RequestParam(defaultValue = "AVAILABLE") Scope scope,
                   @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var user = actors.member(principal);
        var pageable = PageRequest.of(page, size);
        var result = switch (scope) {
            case AVAILABLE -> queries.availableForExecutor(user.getId(), pageable);
            case OWNED -> queries.ordersOfCustomer(user.getId(), pageable);
            case JOBS -> queries.jobsOfExecutor(user.getId(), pageable);
        };
        return new OrderPage(result.map(OrderView::of).getContent(), page, size, result.hasNext());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Read a public order or an order you participate in")
    OrderView get(Principal principal, @PathVariable @Positive Long id) {
        return OrderView.of(queries.visibleOrder(id, actors.member(principal).getId()));
    }

    @PostMapping
    @Operation(summary = "Create a draft with a per-customer idempotency key")
    ResponseEntity<OrderView> create(Principal principal, @RequestHeader("Idempotency-Key") UUID key,
                                     @Valid @RequestBody DraftRequest draft) {
        var order = orders.createDraft(actors.member(principal), draft.title(), draft.description(), draft.price(), key);
        return ResponseEntity.created(URI.create("/api/v1/orders/" + order.getId())).body(OrderView.of(order));
    }

    @PostMapping("/{id}/actions/{action}")
    @Operation(summary = "Apply a permitted order transition")
    OrderView transition(Principal principal, @PathVariable @Positive Long id, @PathVariable Action action,
                         @Valid @RequestBody(required = false) TransitionRequest body) {
        var actor = actors.member(principal);
        return OrderView.of(switch (action) {
            case PUBLISH -> lifecycle.publish(id, actor);
            case CAPTURE -> lifecycle.capture(id, actor);
            case START -> lifecycle.startWork(id, actor);
            case DELIVER -> lifecycle.deliver(id, actor);
            case APPROVE -> lifecycle.approve(id, actor);
            case CANCEL -> lifecycle.cancel(id, actor, body == null ? null : body.reason());
        });
    }

    @PostMapping("/{id}/reviews")
    @Operation(summary = "Rate the other participant of a completed order")
    ReviewView review(Principal principal, @PathVariable @Positive Long id, @Valid @RequestBody ReviewRequest body) {
        var review = reviews.submit(id, actors.member(principal), body.rating(), body.body());
        return new ReviewView(review.getId(), review.getRating(), review.getBody());
    }

    enum Scope { AVAILABLE, OWNED, JOBS }

    enum Action { PUBLISH, CAPTURE, START, DELIVER, APPROVE, CANCEL }

    record DraftRequest(@NotBlank @Size(min = 5, max = 255) String title,
                        @NotBlank @Size(min = 10, max = 4_000) String description,
                        @NotNull @DecimalMin(value = "0", inclusive = false)
                        @Digits(integer = 15, fraction = 4) BigDecimal price) {
    }

    record TransitionRequest(@Size(max = 255) String reason) {
    }

    record ReviewRequest(@NotNull @Min(1) @Max(5) Integer rating, @Size(max = 4_000) String body) {
    }

    record ReviewView(Long id, int rating, String body) {
    }

    record OrderPage(List<OrderView> items, int page, int size, boolean hasNext) {
    }

    record OrderView(Long id, String title, String description, BigDecimal price, OrderStatus status,
                     Instant acceptDeadline, Instant autoApproveAt, Instant createdAt) {
        static OrderView of(OrderEntity order) {
            return new OrderView(order.getId(), order.getTitle(), order.getDescription(), order.getPrice(),
                    order.getStatus(), order.getAcceptDeadline(), order.getAutoApproveAt(), order.getCreatedAt());
        }
    }
}
