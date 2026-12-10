import 'dotenv/config';

import makeWASocket, {
    useMultiFileAuthState,
    DisconnectReason,
    downloadMediaMessage,
    jidNormalizedUser
} from '@whiskeysockets/baileys';

import pino from 'pino';

const logger = pino({ level: 'silent' });

const BASE = process.env.FRESHPLATE_API_URL;
const TOKEN = process.env.FRESHPLATE_API_TOKEN;
const ALLOWED = process.env.FRESHPLATE_ALLOWED_NUMBER;

const MAX_IMAGE = 10 * 1024 * 1024;

if (!BASE || !TOKEN || !ALLOWED) {
    throw new Error('Missing FreshPlate configuration.');
}

if (BASE !== 'http://127.0.0.1:8765') {
    throw new Error('Backend must remain local.');
}

const processed = new Set();

let queue = Promise.resolve();
let pending = 0;

function isAuthorised(msg) {
    const candidates = [
        msg.key.remoteJid,
        msg.key.remoteJidAlt
    ].filter(Boolean);

    return candidates.some(jid => {
        const normal = jidNormalizedUser(jid);
        return normal === `${ALLOWED}@s.whatsapp.net`;
    });
}

async function callBackend(sender, text, image) {
    const headers = {
        'X-FreshPlate-Token': TOKEN
    };

    let endpoint;
    let body;

    if (image) {
        endpoint = '/image';

        body = new FormData();

        body.append('sender', sender);
        body.append('text', text);

        body.append(
            'image',
            new Blob([image], {
                type: 'application/octet-stream'
            }),
            'food.jpg'
        );

    } else {
        endpoint = '/message';

        headers['Content-Type'] = 'application/json';

        body = JSON.stringify({
            sender,
            text
        });
    }

    const response = await fetch(
        BASE + endpoint,
        {
            method: 'POST',
            headers,
            body,
            signal: AbortSignal.timeout(300000)
        }
    );

    if (!response.ok) {
        throw new Error(
            `Backend HTTP ${response.status}`
        );
    }

    const result = await response.json();

    if (
        result.status !== 'ok' ||
        typeof result.reply !== 'string'
    ) {
        throw new Error('Invalid backend response.');
    }

    return result.reply;
}

async function processMessage(sock, msg) {
    const jid = msg.key.remoteJid;
    const started = Date.now();

    try {
        const content = msg.message;

        const imageMessage = content.imageMessage;

        const text = (
            content.conversation ||
            content.extendedTextMessage?.text ||
            imageMessage?.caption ||
            ''
        ).trim().slice(0, 1000);

        if (!imageMessage && !text) return;

        let image = null;

        console.log('\n========== NEW REQUEST ==========');

        if (imageMessage) {
            console.log('Input type: Food image');

            const declaredSize =
                Number(imageMessage.fileLength || 0);

            if (declaredSize > MAX_IMAGE) {
                await sock.sendMessage(jid, {
                    text: 'Please send an image smaller than 10 MB.'
                });
                return;
            }

            image = await downloadMediaMessage(
                msg,
                'buffer',
                {},
                {
                    logger,
                    reuploadRequest:
                        sock.updateMediaMessage.bind(sock)
                }
            );

            if (!image.length || image.length > MAX_IMAGE) {
                await sock.sendMessage(jid, {
                    text: 'Invalid image size. Please try another photo.'
                });
                return;
            }

            console.log('Image bytes:', image.length);

        } else {
            console.log('Input type: Text');
        }

        const sender = `whatsapp:${ALLOWED}`;

        const backendStart = Date.now();

        const reply = await callBackend(
            sender,
            text,
            image
        );

        console.log(
            'Backend response time:',
            Date.now() - backendStart,
            'ms'
        );

        const sendStart = Date.now();

        await sock.sendMessage(jid, {
            text: reply
        });

        console.log(
            'Reply submission time:',
            Date.now() - sendStart,
            'ms'
        );

        console.log(
            'Bot processing time:',
            Date.now() - started,
            'ms'
        );

        console.log('Request: SUCCESS');

    } catch (error) {
        console.error(
            'Request failed:',
            error.message
        );

        try {
            await sock.sendMessage(jid, {
                text:
                    'FreshPlate could not process this request. ' +
                    'Please check that the Android inference device ' +
                    'is connected and try again.'
            });
        } catch {
            console.error('Error reply could not be submitted.');
        }
    }
}

async function start() {
    const { state, saveCreds } =
        await useMultiFileAuthState('./auth_info');

    const sock = makeWASocket({
        auth: state,
        logger,
        browser: ['FreshPlate', 'Chrome', '1.0.0'],
        markOnlineOnConnect: false,
        syncFullHistory: false
    });

    sock.ev.on('creds.update', saveCreds);

    sock.ev.on('connection.update', update => {
        if (update.connection === 'open') {
            console.log('\n========== FRESHPLATE ONLINE ==========');
            console.log('WhatsApp connection: READY');
            console.log('Authorised sender restriction: ENABLED');
            console.log('Waiting for text or food photographs...');
        }

        if (update.qr) {
            console.log('Pairing required. Run pair.mjs separately.');
        }

        if (update.connection === 'close') {
            const code =
                update.lastDisconnect?.error?.output?.statusCode;

            console.log('Connection closed:', code);

            if (code === DisconnectReason.restartRequired) {
                setTimeout(() => {
                    start().catch(console.error);
                }, 1500);
            } else {
                console.log('Restart the bot manually if required.');
            }
        }
    });

    sock.ev.on('messages.upsert', ({ messages, type }) => {
        if (type !== 'notify') return;

        for (const msg of messages) {
            if (!msg.message || msg.key.fromMe) continue;

            const jid = msg.key.remoteJid || '';

            if (
                !jid.endsWith('@s.whatsapp.net') &&
                !jid.endsWith('@lid')
            ) continue;

            if (!isAuthorised(msg)) {
                console.log('Unapproved sender ignored.');
                continue;
            }

            const timestamp = Number(msg.messageTimestamp || 0);

            if (
                !timestamp ||
                Date.now() / 1000 - timestamp > 120
            ) continue;

            const id = msg.key.id;

            if (!id || processed.has(id)) continue;

            if (pending >= 5) {
                console.log('Request queue full.');
                continue;
            }

            processed.add(id);

            if (processed.size > 10000) {
                processed.delete(
                    processed.values().next().value
                );
            }

            pending++;

            queue = queue
                .then(() => processMessage(sock, msg))
                .catch(error => {
                    console.error('Queue error:', error.message);
                })
                .finally(() => {
                    pending--;
                });
        }
    });
}

start().catch(error => {
    console.error('Startup failed:', error.message);
    process.exitCode = 1;
});
