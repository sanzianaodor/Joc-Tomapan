package com.tomapan.model;

import lombok.Data;

import java.util.HashMap;
import java.util.Map;

@Data
public class Player {
    private String name;
    private int score;
    private Map<String, String> currentAnswers = new HashMap<>();
}
