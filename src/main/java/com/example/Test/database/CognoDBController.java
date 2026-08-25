package com.example.Test.database;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/cognodb")
public class CognoDBController {

    private final CognoDBDatasetLoader loader;

    public CognoDBController(CognoDBDatasetLoader loader) {
        this.loader = loader;
    }
    @GetMapping("/clear")
    public String clearDatabase() {

        try {

            loader.clearDatabase();

            return "CognoDB cleared successfully";

        } catch (Exception e) {

            e.printStackTrace();

            return "Clear failed: " + e.getMessage();
        }
    }
    @GetMapping("/verify")
    public String verifyDataset() {

        loader.verifyDataset();

        return "Verification completed";
    }

    @GetMapping("/load")
    public String loadDataset() {

        try {

            loader.loadDataset();

            return "Dataset loaded successfully";

        } catch (Exception e) {

            e.printStackTrace();

            return "Dataset loading failed: "
                    + e.getMessage();
        }
    }
}
