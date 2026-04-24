package com.tomapan.model;

import lombok.Data;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Data
public class GameRoom {
    private String roomId;
    private String currentLetter;
    private boolean roundActive;

    private Map<String, Player> players = new ConcurrentHashMap<>();
    private List<String> playersThatStopped = new ArrayList<>();

    private int roundDurationSec;
    private long roundEndsAtMillis;

    // ✅ pentru sincronizare countdown pe toate device-urile
    private long serverNowMillis;

    // ✅ validari ultima runda
    private Map<String, Map<String, String>> lastValidation = new HashMap<>();
}
