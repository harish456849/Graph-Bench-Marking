package com.example.Test.dataset;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/dataset")
public class DatasetController {

    private final PokecDatasetPreparator preparator;

    public DatasetController(PokecDatasetPreparator preparator) {
        this.preparator = preparator;
    }

    @GetMapping("/prepare")
    public String prepareDataset() {

        try {
            preparator.prepareDataset();
            return "Dataset prepared successfully";
        } catch (Exception e) {
            e.printStackTrace();
            return "Dataset preparation failed: " + e.getMessage();
        }
    }
}
