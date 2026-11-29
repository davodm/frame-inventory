package com.global.ct.frameinventory.frame;

import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class FrameOptionsController {

    private final FrameOptionsService optionsService;

    FrameOptionsController(FrameOptionsService optionsService) {
        this.optionsService = optionsService;
    }

    @GetMapping(path = "/api/meta/options", produces = MediaType.APPLICATION_JSON_VALUE)
    OptionsResponse getOptions() {
        FrameOptions options = optionsService.getOptions();
        return new OptionsResponse(List.of(FrameStatus.values()), List.of(DisplayType.values()),
                List.of(FrameEnvironment.values()), List.of(SizeClass.values()), List.of(PricingGrade.values()),
                options.regions(),
                options.towns().stream().map(town -> new TownOption(town.region(), town.town())).toList(),
                options.formats().stream()
                        .map(format -> new FormatOption(format.formatCode(), format.sizeGroupCode()))
                        .toList());
    }

    record OptionsResponse(
            List<FrameStatus> statuses,
            List<DisplayType> displayTypes,
            List<FrameEnvironment> environments,
            List<SizeClass> sizeClasses,
            List<PricingGrade> pricingGrades,
            List<String> regions,
            List<TownOption> towns,
            List<FormatOption> formats) {
    }

    record TownOption(String region, String town) {
    }

    record FormatOption(String formatCode, String sizeGroupCode) {
    }
}
