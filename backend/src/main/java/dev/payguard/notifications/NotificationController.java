package dev.payguard.notifications;

import dev.payguard.common.ApiException;
import dev.payguard.common.PageResponse;
import dev.payguard.security.CurrentUser;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Page;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    public record NotificationView(UUID id, String type, String title, String message, Notification.Severity severity,
                                   boolean read, String emailStatus, String link, Instant createdAt) { }

    private final NotificationRepository repo;

    public NotificationController(NotificationRepository repo) { this.repo = repo; }

    @GetMapping
    public PageResponse<NotificationView> list(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
                                               @RequestParam(defaultValue = "false") boolean unreadOnly) {
        UUID uid = CurrentUser.get().userId();
        var pr = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50));
        Page<Notification> res = unreadOnly ? repo.findByUserIdAndReadFalseOrderByCreatedAtDesc(uid, pr) : repo.findByUserIdOrderByCreatedAtDesc(uid, pr);
        return PageResponse.of(res, NotificationController::view);
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unread() {
        return Map.of("count", repo.countByUserIdAndReadFalse(CurrentUser.get().userId()));
    }

    @PostMapping("/{id}/read")
    public NotificationView read(@PathVariable UUID id) {
        Notification n = repo.findById(id).filter(x -> x.getUserId().equals(CurrentUser.get().userId()))
                .orElseThrow(() -> ApiException.notFound("Notification not found"));
        n.setRead(true);
        return view(repo.save(n));
    }

    @PostMapping("/read-all")
    @Transactional
    public Map<String, Integer> readAll() {
        return Map.of("updated", repo.markAllRead(CurrentUser.get().userId()));
    }

    private static NotificationView view(Notification n) {
        return new NotificationView(n.getId(), n.getType(), n.getTitle(), n.getMessage(), n.getSeverity(), n.isRead(), n.getEmailStatus(), n.getLink(), n.getCreatedAt());
    }
}
