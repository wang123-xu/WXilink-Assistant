package dev.wxassistant.wechat;

import dev.wxassistant.chat.ConversationService;
import dev.wxassistant.wechat.WechatBindingService.BindingView;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping("/api/wechat/binding")
class WechatBindingController {
    private final WechatBindingService bindings;
    private final ConversationService conversations;

    WechatBindingController(WechatBindingService bindings, ConversationService conversations) {
        this.bindings = bindings;
        this.conversations = conversations;
    }

    @GetMapping
    BindingView status(Principal principal) {
        return bindings.status(conversations.userId(principal.getName()));
    }

    @PostMapping
    BindingView start(Principal principal) {
        return bindings.start(conversations.userId(principal.getName()));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unbind(Principal principal) {
        bindings.unbind(conversations.userId(principal.getName()));
    }
}
