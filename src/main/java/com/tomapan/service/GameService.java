package com.tomapan.service;

import com.tomapan.model.GameRoom;
import com.tomapan.model.Player;
import com.tomapan.repository.ValidWordRepository;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;

@Service
public class GameService {

    private final ValidWordRepository wordRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final LeaderboardService leaderboardService;

    private final Map<String, GameRoom> activeRooms = new ConcurrentHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    private final Map<String, ScheduledFuture<?>> roomTimers = new ConcurrentHashMap<>();

    private static final List<String> CATEGORIES =
            Arrays.asList("TARI", "ORASE", "MUNTI", "APE", "PLANTE", "ANIMALE", "NUME");


    private static final String RARE_LETTERS = "QWYKX";

    private static final String COMMON_LETTERS = "ABCDEFGHIJKLMNOPRSTUVZ";
    private final Random random = new Random();


    public GameService(ValidWordRepository wordRepository,
                       SimpMessagingTemplate messagingTemplate,
                       LeaderboardService leaderboardService) {
        this.wordRepository = wordRepository;
        this.messagingTemplate = messagingTemplate;
        this.leaderboardService = leaderboardService;
    }

    private void stampServerNow(GameRoom room) {
        if (room != null) room.setServerNowMillis(System.currentTimeMillis());
    }

    public String createRoom(int durationSec) {
        if (durationSec != 30 && durationSec != 60 && durationSec != 90) durationSec = 60;

        String code = UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        GameRoom room = new GameRoom();
        room.setRoomId(code);
        room.setRoundActive(false);
        room.setCurrentLetter("ASTEPTARE");
        room.setPlayersThatStopped(new ArrayList<>());
        room.setRoundDurationSec(durationSec);
        room.setRoundEndsAtMillis(0);
        room.setLastValidation(new HashMap<>());
        stampServerNow(room);

        activeRooms.put(code, room);
        System.out.println(">>> ROOM CREATED " + code + " durationSec=" + durationSec);
        return code;
    }

    public GameRoom joinRoom(String roomId, String playerName) {
        GameRoom room = activeRooms.get(roomId);
        if (room == null) return null;

        room.getPlayers().computeIfAbsent(playerName, k -> {
            Player p = new Player();
            p.setName(playerName);
            p.setScore(0);
            p.setCurrentAnswers(new HashMap<>());
            return p;
        });

        stampServerNow(room);
        return room;
    }


    public synchronized GameRoom startRound(String roomId) {
        GameRoom room = activeRooms.get(roomId);
        if (room == null) return null;

        cancelRoomTimer(roomId);

        int durationSec = room.getRoundDurationSec();
        if (durationSec != 30 && durationSec != 60 && durationSec != 90) durationSec = 60;
        room.setRoundDurationSec(durationSec);


        String selectedLetter;
        int chance = random.nextInt(100);


        if (chance < 5) {
            int idx = random.nextInt(RARE_LETTERS.length());
            selectedLetter = String.valueOf(RARE_LETTERS.charAt(idx));
        } else {

            int idx = random.nextInt(COMMON_LETTERS.length());
            selectedLetter = String.valueOf(COMMON_LETTERS.charAt(idx));
        }

        room.setCurrentLetter(selectedLetter);
        room.setRoundActive(true);

        room.setPlayersThatStopped(new ArrayList<>());
        room.getPlayers().values().forEach(p -> p.setCurrentAnswers(new HashMap<>()));

        room.setRoundEndsAtMillis(System.currentTimeMillis() + durationSec * 1000L);

        room.setLastValidation(new HashMap<>());
        stampServerNow(room);

        scheduleAutoStop(roomId, durationSec);

        System.out.println(">>> START " + roomId + " letter=" + selectedLetter + " duration=" + durationSec + "s");
        return room;
    }

    private void scheduleAutoStop(String roomId, int durationSec) {
        ScheduledFuture<?> future = scheduler.schedule(() -> {
            GameRoom room = activeRooms.get(roomId);
            if (room == null) return;

            if (!room.isRoundActive()) return;
            if (System.currentTimeMillis() < room.getRoundEndsAtMillis()) return;

            System.out.println(">>> AUTO-STOP for room " + roomId);

            GameRoom updated = stopRoundGlobalInternal(roomId, "AUTO_STOP", null);
            if (updated != null) {
                messagingTemplate.convertAndSend("/topic/room/" + roomId, updated);
            }
        }, durationSec, TimeUnit.SECONDS);

        roomTimers.put(roomId, future);
    }

    private void cancelRoomTimer(String roomId) {
        ScheduledFuture<?> old = roomTimers.remove(roomId);
        if (old != null) old.cancel(false);
    }

    public GameRoom updatePlayerAnswers(String roomId, Player playerUpdate) {
        GameRoom room = activeRooms.get(roomId);
        if (room == null) return null;

        if (!room.isRoundActive()) return room;

        Player existing = room.getPlayers().get(playerUpdate.getName());
        if (existing != null) {
            existing.setCurrentAnswers(
                    playerUpdate.getCurrentAnswers() != null ? playerUpdate.getCurrentAnswers() : new HashMap<>()
            );
        }

        stampServerNow(room);
        return room;
    }

    public GameRoom stopRoundGlobal(String roomId, Player stopper) {
        return stopRoundGlobalInternal(roomId, stopper.getName(), stopper);
    }

    private synchronized GameRoom stopRoundGlobalInternal(String roomId, String stopperName, Player stopperObjNullable) {
        GameRoom room = activeRooms.get(roomId);
        if (room == null) return null;

        if (!room.isRoundActive()) return room;

        cancelRoomTimer(roomId);

        if (stopperObjNullable != null) {
            Player p = room.getPlayers().get(stopperObjNullable.getName());
            if (p != null) {
                p.setCurrentAnswers(
                        stopperObjNullable.getCurrentAnswers() != null ? stopperObjNullable.getCurrentAnswers() : new HashMap<>()
                );
            }
        }

        if (room.getPlayersThatStopped() == null) room.setPlayersThatStopped(new ArrayList<>());
        if (!room.getPlayersThatStopped().contains(stopperName)) {
            room.getPlayersThatStopped().add(stopperName);
        }

        room.setRoundActive(false);

        GameRoom updated = calculateScoresAndValidation(roomId);

        if (stopperObjNullable != null && updated != null) {
            applyStopperPenalty(updated, stopperObjNullable.getName());
            for (Player p : updated.getPlayers().values()) {
                leaderboardService.updateBestScoreIfHigher(p.getName(), p.getScore());
            }
        }

        stampServerNow(updated);
        return updated;
    }

    private void applyStopperPenalty(GameRoom room, String stopperPlayerName) {
        Player stopper = room.getPlayers().get(stopperPlayerName);
        if (stopper == null) return;

        Map<String, Map<String, String>> validationAll = room.getLastValidation();
        if (validationAll == null) return;

        Map<String, String> myValidation = validationAll.get(stopperPlayerName);
        if (myValidation == null) return;

        int wrongCount = 0;
        for (String cat : CATEGORIES) {
            String st = myValidation.getOrDefault(cat, "EMPTY");
            if (!"CORRECT".equals(st)) wrongCount++;
        }

        int penalty = wrongCount * 5;
        if (penalty > 0) {
            stopper.setScore(stopper.getScore() - penalty);
        }
    }

    private GameRoom calculateScoresAndValidation(String roomId) {
        GameRoom room = activeRooms.get(roomId);
        if (room == null) return null;

        room.setRoundActive(false);

        String letter = room.getCurrentLetter() != null ? room.getCurrentLetter().trim().toUpperCase() : "";

        // 1) Validari
        Map<String, Map<String, String>> validation = new HashMap<>();

        for (Player p : room.getPlayers().values()) {
            Map<String, String> perCat = new HashMap<>();
            Map<String, String> ansMap = p.getCurrentAnswers() != null ? p.getCurrentAnswers() : new HashMap<>();

            for (String category : CATEGORIES) {
                String answer = ansMap.getOrDefault(category, "");
                answer = answer == null ? "" : answer.trim().toUpperCase();

                if (answer.isEmpty()) {
                    perCat.put(category, "EMPTY");
                    continue;
                }
                if (answer.length() < 2) {
                    perCat.put(category, "WRONG");
                    continue;
                }
                if (!letter.isEmpty() && !answer.toUpperCase().startsWith(letter.toUpperCase())) {
                    perCat.put(category, "WRONG");
                    continue;
                }
                boolean okDb = wordRepository.existsByCategoryAndWordIgnoreCase(category, answer);
                perCat.put(category, okDb ? "CORRECT" : "WRONG");
            }
            validation.put(p.getName(), perCat);
        }
        room.setLastValidation(validation);

        // 2) Scor
        for (String category : CATEGORIES) {
            Map<String, String> validAnswersByPlayer = new HashMap<>();
            for (Player p : room.getPlayers().values()) {
                Map<String, String> perCat = validation.getOrDefault(p.getName(), Collections.emptyMap());
                if (!"CORRECT".equals(perCat.get(category))) continue;

                String ans = p.getCurrentAnswers().getOrDefault(category, "");
                ans = ans == null ? "" : ans.trim().toUpperCase();
                if (!ans.isEmpty()) validAnswersByPlayer.put(p.getName(), ans);
            }

            if (validAnswersByPlayer.size() == 1) {
                String winnerName = validAnswersByPlayer.keySet().iterator().next();
                Player winner = room.getPlayers().get(winnerName);
                if (winner != null) winner.setScore(winner.getScore() + 20);
            } else if (validAnswersByPlayer.size() > 1) {
                Map<String, Integer> freq = new HashMap<>();
                for (String ans : validAnswersByPlayer.values()) {
                    freq.put(ans, freq.getOrDefault(ans, 0) + 1);
                }
                for (Map.Entry<String, String> e : validAnswersByPlayer.entrySet()) {
                    String playerName = e.getKey();
                    String ans = e.getValue();
                    int points = (freq.getOrDefault(ans, 0) == 1) ? 10 : 5;
                    Player pl = room.getPlayers().get(playerName);
                    if (pl != null) pl.setScore(pl.getScore() + points);
                }
            }
        }

        // 3) SALVARE
        for (Player p : room.getPlayers().values()) {
            leaderboardService.updateBestScoreIfHigher(p.getName(), p.getScore());
        }

        return room;
    }
}