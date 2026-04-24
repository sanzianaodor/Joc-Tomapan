let stompClient = null;
let currentRoom = null;
let myName = null;

const CATEGORIES = ["TARI", "ORASE", "MUNTI", "APE", "PLANTE", "ANIMALE", "NUME"];

const getStartButton = () => document.getElementById("startButton");
const getStopButton  = () => document.getElementById("stopButton");

let submitTimer = null;
const SUBMIT_DEBOUNCE_MS = 500;
let isRoundActiveClient = false;

let countdownInterval = null;
let serverOffsetMs = 0;


function loadGlobalLeaderboard() {
    fetch('/api/leaderboard')
        .then(res => res.json())
        .then(data => {
            const list = document.getElementById("global-leaderboard-list");
            if (!list) return;

            list.innerHTML = "";
            if (!data || data.length === 0) {
                list.innerHTML = "<li>Niciun scor încă.</li>";
                return;
            }

            data.forEach((entry, index) => {
                // Handle Map.Entry serialization: key=Name, value=Score
                const name = entry.key || Object.keys(entry)[0];
                const score = entry.value !== undefined ? entry.value : entry[name];

                const li = document.createElement("li");
                li.innerHTML = `
                    <span><span class="rank">#${index + 1}</span> ${name}</span>
                    <strong>${score}</strong>
                `;
                list.appendChild(li);
            });
        })
        .catch(err => console.error("Err leaderboard:", err));
}

// Incarca topul cand se deschide pagina
document.addEventListener("DOMContentLoaded", () => {
    loadGlobalLeaderboard();
});

function getRoundLetter() {
    const l = (document.getElementById("displayLetter")?.innerText || "").trim().toUpperCase();
    if (!l || l === "-" || l === "ASTEPTARE") return "";
    return l;
}

function collectAnswers() {
    const answers = {};
    CATEGORIES.forEach(id => {
        const el = document.getElementById(id);
        if (!el) return;
        const val = (el.value || "").trim();
        if (val !== "") answers[id] = val.toUpperCase();
    });
    return answers;
}

function clearAnswerClasses() {
    CATEGORIES.forEach(id => {
        const el = document.getElementById(id);
        if (!el) return;
        el.classList.remove("correct", "wrong");
    });
}

function applyValidationColors(room) {
    const all = room.lastValidation || {};
    const my = all[myName];
    if (!my) return;

    CATEGORIES.forEach(cat => {
        const el = document.getElementById(cat);
        if (!el) return;

        el.classList.remove("correct", "wrong");

        const status = my[cat];
        if (status === "CORRECT") el.classList.add("correct");
        else if (status === "WRONG") el.classList.add("wrong");
    });
}

function validateForStop() {
    const letter = getRoundLetter();
    if (!isRoundActiveClient || !letter) {
        getStopButton().disabled = true;
        return { ok: false, message: "" };
    }

    let ok = true;
    let message = "";

    for (const cat of CATEGORIES) {
        const el = document.getElementById(cat);
        if (!el) continue;

        const v = (el.value || "").trim().toUpperCase();

        if (v.length === 0) {
            ok = false;
            message = "Completează toate câmpurile.";
            break;
        }
        if (v.length < 2) {
            ok = false;
            message = "Fiecare cuvânt trebuie să aibă minim 2 caractere.";
            break;
        }
        if (!v.toUpperCase().startsWith(letter.toUpperCase())) {
            ok = false;
            message = `Toate răspunsurile trebuie să înceapă cu litera ${letter}.`;
            break;
        }
    }

    getStopButton().disabled = !ok;
    return { ok, message };
}

function showStopMessage(msg) {
    const el = document.getElementById("stopMessage");
    if (!el) return;
    el.innerText = msg || "";
}

function submitAnswersLive() {
    if (!stompClient || !currentRoom || !myName) return;
    if (!isRoundActiveClient) return;

    const playerObj = { name: myName, currentAnswers: collectAnswers() };
    stompClient.send("/app/submit/" + currentRoom, {}, JSON.stringify(playerObj));
}

function scheduleLiveSubmit() {
    clearTimeout(submitTimer);
    submitTimer = setTimeout(submitAnswersLive, SUBMIT_DEBOUNCE_MS);
}

function bindInputsForLiveSubmitAndStopValidation() {
    CATEGORIES.forEach(id => {
        const el = document.getElementById(id);
        if (!el) return;

        el.removeEventListener("input", onTyping);
        el.addEventListener("input", onTyping);
    });
}

function onTyping() {
    scheduleLiveSubmit();
    const res = validateForStop();
    showStopMessage(res.ok ? "" : res.message);
}

function setInputStatus(disabled) {
    CATEGORIES.forEach(id => {
        const input = document.getElementById(id);
        if (input) input.disabled = disabled;
    });
}

function startCountdown(roomEndsAtMillis) {
    clearInterval(countdownInterval);
    const timerEl = document.getElementById("timer");
    if (!timerEl || !roomEndsAtMillis) return;

    countdownInterval = setInterval(() => {
        const nowSynced = Date.now() + serverOffsetMs;
        const diff = roomEndsAtMillis - nowSynced;
        const sec = Math.max(0, Math.ceil(diff / 1000));
        timerEl.innerText = "Timp rămas: " + sec + "s";
        if (sec <= 0) clearInterval(countdownInterval);
    }, 250);
}



function createRoom() {
    const timeSelect = document.getElementById("timeSelectLogin");
    const durationSec = timeSelect ? parseInt(timeSelect.value) : 60;

    fetch(`/api/create?durationSec=${encodeURIComponent(durationSec)}`, { method: 'POST' })
        .then(res => res.text())
        .then(code => {
            document.getElementById("roomCode").value = code;
            alert(`Camera creata cu timp ${durationSec} sec. Cod: ${code}`);
        })
        .catch(() => alert("Eroare la creare camera. Verifica backend-ul."));
}

function joinRoom() {
    currentRoom = (document.getElementById("roomCode").value || "").trim();
    myName = (document.getElementById("playerName").value || "").trim();

    if (!currentRoom || !myName) { alert("Introdu cod și nume!"); return; }

    const socket = new SockJS('/tomapan-websocket');
    stompClient = Stomp.over(socket);

    stompClient.connect({}, function () {
        document.getElementById("login-area").style.display = "none";
        document.getElementById("game-area").style.display = "block";
        document.getElementById("displayRoom").innerText = currentRoom;

        stompClient.subscribe('/topic/room/' + currentRoom, function (gameRoom) {
            updateGameState(JSON.parse(gameRoom.body));
        });

        stompClient.send("/app/join/" + currentRoom, {}, myName);

        setInputStatus(true);
        bindInputsForLiveSubmitAndStopValidation();
        clearAnswerClasses();
        showStopMessage("");

    }, function (error) {
        console.error("STOMP Error:", error);
        alert("Nu s-a putut conecta la server.");
    });
}

function startRound() {
    if (!stompClient || !currentRoom) return;
    stompClient.send("/app/start/" + currentRoom, {}, {});
    getStartButton().disabled = true;
}

function stopRound() {
    if (!stompClient || !currentRoom || !myName) return;

    const res = validateForStop();
    if (!res.ok) {
        showStopMessage(res.message || "Nu poți da STOP încă.");
        return;
    }

    isRoundActiveClient = false;
    clearTimeout(submitTimer);

    getStopButton().disabled = true;
    setInputStatus(true);

    const playerObj = { name: myName, currentAnswers: collectAnswers() };
    stompClient.send("/app/stop/" + currentRoom, {}, JSON.stringify(playerObj));
}



let lastRoundActive = null;
let lastLetter = null;

function updateGameState(room) {
    isRoundActiveClient = !!room.roundActive;

    if (typeof room.serverNowMillis === "number" && room.serverNowMillis > 0) {
        serverOffsetMs = room.serverNowMillis - Date.now();
    }

    document.getElementById("displayLetter").innerText = room.currentLetter || "ASTEPTARE";

    const durationLabel = document.getElementById("durationLabel");
    if (durationLabel) durationLabel.innerText = (room.roundDurationSec || 60) + " sec";

    const timerEl = document.getElementById("timer");
    if (room.roundActive) {
        startCountdown(room.roundEndsAtMillis);
    } else {
        if (timerEl) timerEl.innerText = "";
        clearInterval(countdownInterval);
    }

    // scoreboard local (sesiune)
    const list = document.getElementById("scoreboard");
    list.innerHTML = "";

    Object.values(room.players || {})
        .sort((a, b) => (b.score || 0) - (a.score || 0))
        .forEach(p => {
            const li = document.createElement("li");
            const isMe = p.name === myName;
            const scoreClass = isMe ? "score" : "";
            const stopStatus = (room.playersThatStopped || []).includes(p.name) ? " (STOP)" : "";
            li.innerHTML = `<span class="${scoreClass}">${p.name}</span>: ${p.score || 0} puncte${stopStatus}`;
            list.appendChild(li);
        });

    if (room.roundActive) {
        const roundJustStarted = (lastRoundActive === false || lastRoundActive === null) && room.roundActive === true;
        const letterChanged = lastLetter !== room.currentLetter;

        if (roundJustStarted || letterChanged) {
            CATEGORIES.forEach(id => {
                const el = document.getElementById(id);
                if (el) el.value = "";
            });
            clearAnswerClasses();
        }

        setInputStatus(false);
        getStartButton().disabled = true;

        const res = validateForStop();
        showStopMessage(res.ok ? "" : res.message);

    } else {
        setInputStatus(true);
        getStartButton().disabled = false;
        getStopButton().disabled = true;
        showStopMessage("");

        const roundJustEnded = lastRoundActive === true && room.roundActive === false;
        if (roundJustEnded && room.currentLetter && room.currentLetter !== "ASTEPTARE") {
            applyValidationColors(room);
            alert("Runda s-a terminat! Scorurile au fost calculate.");


            setTimeout(loadGlobalLeaderboard, 1000);
        }
    }

    lastRoundActive = room.roundActive;
    lastLetter = room.currentLetter;
}