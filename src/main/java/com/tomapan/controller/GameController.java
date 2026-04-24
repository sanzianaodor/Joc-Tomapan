package com.tomapan.controller;

import com.tomapan.model.GameRoom;
import com.tomapan.model.Player;
import com.tomapan.service.GameService;
import com.tomapan.service.LeaderboardService; // <--- NOU
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.handler.annotation.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
public class GameController {

    @Autowired
    private GameService gameService;

    @Autowired
    private SimpMessagingTemplate messagingTemplate;

    @Autowired
    private LeaderboardService leaderboardService;

    @PostMapping("/api/create")
    public String createRoom(@RequestParam(name = "durationSec", defaultValue = "60") int durationSec) {
        System.out.println(">>> CREATE ROOM durationSec=" + durationSec);
        return gameService.createRoom(durationSec);
    }

    @MessageMapping("/join/{roomId}")
    @SendTo("/topic/room/{roomId}")
    public GameRoom joinGame(@DestinationVariable String roomId, String playerName) {
        return gameService.joinRoom(roomId, playerName);
    }

    @MessageMapping("/start/{roomId}")
    @SendTo("/topic/room/{roomId}")
    public GameRoom startGame(@DestinationVariable String roomId) {
        return gameService.startRound(roomId);
    }



    @MessageMapping("/stop/{roomId}")
    public void stopRound(@DestinationVariable String roomId, Player stopper) {
        GameRoom updatedRoom = gameService.stopRoundGlobal(roomId, stopper);
        if (updatedRoom != null) {
            messagingTemplate.convertAndSend("/topic/room/" + roomId, updatedRoom);
        }
    }

    // Endpoint pentru Top Scoruri
    @GetMapping("/api/leaderboard")
    public List<Map.Entry<String, Integer>> getLeaderboard() {
        return leaderboardService.getTopScores(3);
    }
}