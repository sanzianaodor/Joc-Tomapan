package com.tomapan.service;

import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class LeaderboardService {

    private static final String FILE_PATH = "leaderboard.csv";

    // Returneaza top N jucatori
    public List<Map.Entry<String, Integer>> getTopScores(int limit) {
        Map<String, Integer> scores = readScoresFromFile();

        return scores.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue())) // Sortare descrescatoare
                .limit(limit)
                .collect(Collectors.toList());
    }

    /**
     * Verifica daca scorul curent din sesiune este mai mare decat recordul existent in CSV.
     * Daca DA, actualizeaza fisierul.
     */
    public synchronized void updateBestScoreIfHigher(String playerName, int currentSessionScore) {
        Map<String, Integer> allScores = readScoresFromFile();

        int oldBest = allScores.getOrDefault(playerName, 0);

        // Daca scorul din sesiunea asta e mai mare decat ce aveam in CSV, actualizam
        if (currentSessionScore > oldBest) {
            allScores.put(playerName, currentSessionScore);
            writeScoresToFile(allScores);
            System.out.println(">>> NEW RECORD for " + playerName + ": " + currentSessionScore);
        }
    }

    private Map<String, Integer> readScoresFromFile() {
        Map<String, Integer> scores = new HashMap<>();
        File file = new File(FILE_PATH);

        if (!file.exists()) return scores;

        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {

            String line;
            while ((line = br.readLine()) != null) {
                String[] parts = line.split(",", -1);
                if (parts.length >= 2) {
                    String name = parts[0].trim();
                    try {
                        int score = Integer.parseInt(parts[1].trim());
                        scores.put(name, score);
                    } catch (NumberFormatException ignored) {}
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
        return scores;
    }

    private void writeScoresToFile(Map<String, Integer> scores) {
        try (BufferedWriter bw = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(FILE_PATH), StandardCharsets.UTF_8))) {

            for (Map.Entry<String, Integer> entry : scores.entrySet()) {
                bw.write(entry.getKey() + "," + entry.getValue());
                bw.newLine();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}