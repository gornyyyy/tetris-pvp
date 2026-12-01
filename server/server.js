const http = require('http');
const express = require('express');
const WebSocket = require('ws');
const crypto = require('crypto');
const mysql = require('mysql2/promise');
const bcrypt = require('bcrypt');

// --- Настройки защиты и БД ---
const MAX_PAYLOAD_BYTES = 4096;
const RATE_LIMIT = 30;
const RATE_WINDOW_MS = 1000;
const HEARTBEAT_MS = 30000;
const EMPTY_ROOM_TTL_MS = 5 * 60 * 1000;
const PORT = process.env.PORT || 8080;

const pool = mysql.createPool({
    host: 'localhost',
    user: 'tetris_user',
    password: '6688',
    database: 'tetris-pvp',
    waitForConnections: true,
    connectionLimit: 10,
    allowPublicKeyRetrieval: true
});

const app = express();
app.use(express.json());

const path = require('path');
app.use(express.static(path.join(__dirname, 'public')));

const server = http.createServer(app);
const wss = new WebSocket.Server({ server, maxPayload: MAX_PAYLOAD_BYTES });

server.listen(PORT, '0.0.0.0', () => {
    console.log(`Server listening on http://0.0.0.0:${PORT} and ws://0.0.0.0:${PORT}`);
});

const rooms = new Map();

// --- Логирование ---
function ts() { return new Date().toISOString().substring(11, 23); }
function log(...args) { console.log(`[${ts()}]`, ...args); }
function logErr(...args) { console.error(`[${ts()}] ERROR`, ...args); }
function roomInfo(roomId, room) {
    const p0 = room.players[0] ? `p1(${room.nicknames[0]})` : '—';
    const p1 = room.players[1] ? `p2(${room.nicknames[1]})` : '—';
    return `room=${roomId} [${p0} | ${p1}]`;
}

function send(ws, obj) {
    if (ws && ws.readyState === WebSocket.OPEN) {
        ws.send(JSON.stringify(obj));
    }
}

function broadcast(room, obj, except = null) {
    for (const p of room.players) {
        if (p && p !== except) send(p, obj);
    }
}

function newRoom() {
    return {
        players: [null, null],
        usernames: [null, null], // Для БД
        nicknames: [null, null], // Для отображения
        scores: [{ score: 0, level: 1, lines: 0 }, { score: 0, level: 1, lines: 0 }],
        cleanupTimer: null,
        startLevel: 1,
        garbageEnabled: true,
        isPrivate: false,
        seed: null,
        matchStarted: false,
    };
}

function handleJoin(ws, room, roomId, username, nickname) {
    if (ws.roomId === roomId && ws.slot !== null && room.players[ws.slot] === ws) {
        const opp = 1 - ws.slot;
        send(ws, { type: 'joined', roomId, playerId: ws.slot === 0 ? 'p1' : 'p2', opponentConnected: !!room.players[opp], opponentName: room.nicknames[opp] || null });
        return;
    }

    if (ws.roomId && ws.roomId !== roomId) handleLeave(ws);

    if (room.players[0] && room.players[1]) {
        return send(ws, { type: 'error', message: 'room_full' });
    }

    const slot = room.players[0] ? 1 : 0;
    room.players[slot] = ws;
    room.usernames[slot] = username;
    room.nicknames[slot] = nickname;
    ws.roomId = roomId;
    ws.slot = slot;
    ws.username = username;

    if (room.cleanupTimer) { clearTimeout(room.cleanupTimer); room.cleanupTimer = null; }
    log(`  ${nickname} (${username}) joined ${roomInfo(roomId, room)}`);

    const opponentSlot = 1 - slot;
    send(ws, { type: 'joined', roomId, playerId: slot === 0 ? 'p1' : 'p2', opponentConnected: !!room.players[opponentSlot], opponentName: room.nicknames[opponentSlot] || null });

    const other = room.players[opponentSlot];
    if (other) {
        send(other, { type: 'joined', roomId, playerId: other.slot === 0 ? 'p1' : 'p2', opponentConnected: true, opponentName: nickname });
        const seed = crypto.randomInt(0, 2147483647);
        room.seed = seed;
        room.matchStarted = true; 
        broadcast(room, { type: 'start', seed, startLevel: room.startLevel, enableGarbage: room.garbageEnabled });
        log(`  start match in ${roomId} seed=${seed}`);
    }
}

function handleLeave(ws) {
    const room = rooms.get(ws.roomId);
    if (!room) return;

    if (room.matchStarted) {
        log(`  room ${ws.roomId} DESTROYED (match started, player disconnected)`);
        broadcast(room, { type: 'opponent_disconnected' });
        rooms.delete(ws.roomId);
        
        ws.roomId = null;
        ws.slot = null;
        ws.username = null;
        return;
    }

    if (ws.slot !== null) {
        room.players[ws.slot] = null;
        room.usernames[ws.slot] = null;
        room.nicknames[ws.slot] = null;
    }
    log(`  ${ws.slot ?? '?'} left ${roomInfo(ws.roomId, room)}`);
    broadcast(room, { type: 'opponent_disconnected' });
    
    if (!room.players[0] && !room.players[1]) {
        if (room.cleanupTimer) clearTimeout(room.cleanupTimer);
        rooms.delete(ws.roomId);
        log(`- room ${ws.roomId} removed (empty)`);
    }
    ws.roomId = null;
    ws.slot = null;
    ws.username = null;
}

// ================= REST API (Авторизация и Статистика) =================

app.get('/download', (req, res) => {
    const apkPath = path.join(__dirname, 'public', 'downloads', 'tetris.apk');
    res.download(apkPath, 'tetris-pvp.apk', (err) => {
        if (err) {
            logErr('APK download failed:', err);
            if (!res.headersSent) res.status(404).send('APK not found');
        }
    });
});

app.post('/api/register', async (req, res) => {
    const { username, password } = req.body;
    if (!username || !password || username.length < 3 || password.length < 4) {
        return res.status(400).json({ error: 'Invalid username or password' });
    }
    try {
        const hash = await bcrypt.hash(password, 10);
        await pool.execute('INSERT INTO users (username, password_hash) VALUES (?, ?)', [username, hash]);
        res.json({ success: true, message: 'Registered' });
    } catch (err) {
        if (err.code === 'ER_DUP_ENTRY') return res.status(409).json({ error: 'Username taken' });
        logErr('Register error:', err);
        res.status(500).json({ error: 'Server error' });
    }
});

app.post('/api/login', async (req, res) => {
    const { username, password } = req.body;
    try {
        const [rows] = await pool.execute('SELECT * FROM users WHERE username = ?', [username]);
        if (rows.length === 0) return res.status(401).json({ error: 'Invalid credentials' });
        const valid = await bcrypt.compare(password, rows[0].password_hash);
        if (!valid) return res.status(401).json({ error: 'Invalid credentials' });
        res.json({ success: true, username: rows[0].username });
    } catch (err) {
        logErr('Login error:', err);
        res.status(500).json({ error: 'Server error' });
    }
});

app.get('/api/stats/:username', async (req, res) => {
    try {
        const [rows] = await pool.execute('SELECT gamemode, score, lvl, is_win FROM gamestats WHERE username = ? ORDER BY score DESC', [req.params.username]);
        res.json({ success: true, stats: rows });
    } catch (err) {
        logErr('Get stats error:', err);
        res.status(500).json({ error: 'Server error' });
    }
});

app.post('/api/sync_stats', async (req, res) => {
    const { username, stats } = req.body; // stats = [{gamemode, score, lvl, is_win}, ...]
    if (!username || !Array.isArray(stats)) return res.status(400).json({ error: 'Invalid data' });
    try {
        const values = stats.map(s => [username, s.score, s.lvl, s.gamemode, s.is_win ? 1 : 0]);
        await pool.query('INSERT INTO gamestats (username, score, lvl, gamemode, is_win) VALUES ?', [values]);
        res.json({ success: true });
    } catch (err) {
        logErr('Sync stats error:', err);
        res.status(500).json({ error: 'Server error' });
    }
});

app.get('/api/leaderboard', async (req, res) => {
    try {
        const modes = ['CLASSIC', 'FAST', 'FINISH'];
        const leaderboard = {};

        for (const mode of modes) {
            const [rows] = await pool.execute(
                `SELECT username, score, lvl, is_win 
                 FROM gamestats 
                 WHERE gamemode = ? 
                 ORDER BY score DESC, lvl DESC 
                 LIMIT 10`,
                [mode]
            );
            leaderboard[mode] = rows;
        }

        res.json({ success: true, leaderboard });
    } catch (err) {
        logErr('Leaderboard error:', err);
        res.status(500).json({ error: 'Server error' });
    }
});
// ================= WebSocket Логика =================

wss.on('connection', (ws, req) => {
    const ip = req.socket.remoteAddress;
    log(`+ client connected from ${ip}`);
    ws.roomId = null; ws.slot = null; ws.username = null;
    ws.isAlive = true;
    ws.on('pong', () => { ws.isAlive = true; });
    ws.rateCount = 0; ws.rateWindowStart = Date.now(); ws.rateLimitNotified = false;

    ws.on('message', (raw) => {
        const now = Date.now();
        if (now - ws.rateWindowStart >= RATE_WINDOW_MS) { ws.rateWindowStart = now; ws.rateCount = 0; ws.rateLimitNotified = false; }
        if (++ws.rateCount > RATE_LIMIT) {
            if (!ws.rateLimitNotified) { ws.rateLimitNotified = true; send(ws, { type: 'error', message: 'rate_limit' }); }
            return;
        }

        let msg;
        try { msg = JSON.parse(raw); } catch (e) { return send(ws, { type: 'error', message: 'invalid_json' }); }

        switch (msg.type) {
            case 'get_rooms': {
                const openRooms = [];
                for (const [id, room] of rooms.entries()) {
                    if (!room.isPrivate) {
                        const playersCount = (room.players[0] ? 1 : 0) + (room.players[1] ? 1 : 0);
                        openRooms.push({
                            roomId: id,
                            creator: room.nicknames[0] || room.nicknames[1] || 'Unknown',
                            startLevel: room.startLevel,
                            garbageEnabled: room.garbageEnabled,
                            players: playersCount
                        });
                    }
                }
                send(ws, { type: 'rooms_list', rooms: openRooms });
                break;
            }
            case 'create_room': {
                const roomId = String(msg.roomId || '').trim().toUpperCase();
                if (!/^[A-Z0-9]{4,8}$/.test(roomId)) return send(ws, { type: 'error', message: 'invalid_room_id' });
                if (rooms.has(roomId)) return send(ws, { type: 'error', message: 'room_exists' });
                
                const room = newRoom();
                room.startLevel = Math.min(15, Math.max(1, (msg.startLevel | 0) || 1));
                room.garbageEnabled = msg.enableGarbage !== false;
                room.isPrivate = msg.isPrivate === true;

                room.cleanupTimer = setTimeout(() => {
                    const r = rooms.get(roomId);
                    if (r && !r.players[0] && !r.players[1]) { rooms.delete(roomId); log(`- room ${roomId} removed (timeout)`); }
                }, EMPTY_ROOM_TTL_MS);

                rooms.set(roomId, room);
                send(ws, { type: 'room_created', roomId });
                break;
            }
            case 'join': {
                const roomId = String(msg.roomId || '').trim().toUpperCase();
                const room = rooms.get(roomId);
                if (!room) return send(ws, { type: 'error', message: 'room_not_found' });
                handleJoin(ws, room, roomId, msg.username || 'anon', msg.name || 'Player');
                break;
            }
            case 'score_update': {
                const room = rooms.get(ws.roomId);
                if (!room || ws.slot === null) return;
                room.scores[ws.slot] = { score: msg.score | 0, level: msg.level | 0, lines: msg.lines | 0 };
                broadcast(room, { type: 'opponent_score', score: msg.score | 0, level: msg.level | 0, lines: msg.lines | 0, gained: msg.gained | 0 }, ws);
                break;
            }
            case 'line_clear': {
                const room = rooms.get(ws.roomId);
                if (!room || ws.slot === null) return;
                const garbage = Math.max(0, (msg.lines | 0) - 1);
                if (room.garbageEnabled && garbage > 0) broadcast(room, { type: 'add_garbage', lines: garbage }, ws);
                break;
            }
            case 'game_over': {
                const room = rooms.get(ws.roomId);
                if (!room || ws.slot === null) return;
                broadcast(room, { type: 'opponent_game_over' }, ws);
                break;
            }
            case 'win': {
                const room = rooms.get(ws.roomId);
                if (!room || ws.slot === null) return;
                broadcast(room, { type: 'opponent_win' }, ws);
                break;
            }
            case 'leave':
                handleLeave(ws);
                break;
            default:
                send(ws, { type: 'error', message: 'unknown_type' });
        }
    });

    ws.on('close', () => { log(`- client disconnected`); handleLeave(ws); });
    ws.on('error', () => handleLeave(ws));
});

const heartbeat = setInterval(() => {
    for (const ws of wss.clients) {
        if (ws.isAlive === false) { ws.terminate(); continue; }
        ws.isAlive = false;
        if (ws.readyState === WebSocket.OPEN) ws.ping();
    }
}, HEARTBEAT_MS);