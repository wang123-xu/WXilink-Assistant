package dev.wxassistant.reminder;

import dev.wxassistant.chat.ConversationService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/reminders")
class ReminderController {
    private final ReminderService reminders;
    private final ConversationService accounts;

    ReminderController(ReminderService reminders, ConversationService accounts) {
        this.reminders = reminders;
        this.accounts = accounts;
    }

    @GetMapping
    List<ReminderService.Reminder> list(Principal principal) {
        return reminders.list(accounts.userId(principal.getName()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ReminderService.Reminder create(Principal principal, @RequestBody Create request) {
        return reminders.create(accounts.userId(principal.getName()), request.title(), request.dueAt());
    }

    @PostMapping("/{id}/complete")
    ReminderService.Reminder complete(Principal principal, @PathVariable String id) {
        return reminders.complete(accounts.userId(principal.getName()), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(Principal principal, @PathVariable String id) {
        reminders.delete(accounts.userId(principal.getName()), id);
    }

    record Create(String title, Instant dueAt) {}
}
