package dev.wxassistant.knowledge;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/model")
class OperatorModelController {

    private final ModelSettings settings;
    private final ModelGateway gateway;

    OperatorModelController(ModelSettings settings, ModelGateway gateway) {
        this.settings = settings;
        this.gateway = gateway;
    }

    @GetMapping
    ModelSettings.Status status() {
        return settings.status();
    }

    @PostMapping
    ModelSettings.Status save(@RequestBody Update change) {
        return settings.save(change.model(), change.apiKey());
    }

    @PostMapping("/test")
    Map<String, String> test() {
        return Map.of("model", gateway.probe(), "message", "模型连通性测试通过。");
    }

    record Update(String model, String apiKey) {}
}
