package dev.wxassistant.knowledge;

import dev.wxassistant.knowledge.CityCatalog.City;
import dev.wxassistant.knowledge.CityCatalog.Section;
import dev.wxassistant.knowledge.KnowledgeService.CityStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/cities")
class CityController {
    private final CityCatalog catalog;
    private final KnowledgeService knowledge;

    private final CityGuideSkill cityGuide;

    CityController(CityCatalog catalog, KnowledgeService knowledge, CityGuideSkill cityGuide) {
        this.catalog = catalog;
        this.knowledge = knowledge;
        this.cityGuide = cityGuide;
    }

    @GetMapping
    List<Summary> list() {
        var statuses = knowledge.cityStatuses();
        return catalog.seeds().stream().map(seed -> {
            City city = seed.city();
            return new Summary(city.slug(), city.name(), city.landmark(), city.summary(), statuses.get(city.slug()));
        }).toList();
    }

    @GetMapping("/guide-status")
    GuideStatus guideStatus() {
        return new GuideStatus(cityGuide.status());
    }

    @GetMapping("/{citySlug}")
    Detail get(@PathVariable String citySlug) {
        City city = catalog.require(citySlug);
        return new Detail(city.slug(), city.name(), city.landmark(), city.summary(),
                knowledge.cityStatuses().get(citySlug), city.sections());
    }

    record GuideStatus(CityGuideSkill.Status status) {}

    record Summary(String slug, String name, String landmark, String summary, CityStatus knowledgeStatus) {}

    record Detail(String slug, String name, String landmark, String summary, CityStatus knowledgeStatus,
                  List<Section> sections) {}
}
