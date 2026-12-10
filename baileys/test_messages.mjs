import makeWASocket, {
    useMultiFileAuthState,
    DisconnectReason
} from '@whiskeysockets/baileys';

import pino from 'pino';

const processed = new Set();

async function start() {
    const { state, saveCreds } =
        await useMultiFileAuthState('./auth_info');

    const sock = makeWASocket({
        auth: state,
        logger: pino({ level: 'silent' }),
        browser: ['FreshPlate', 'Chrome', '1.0.0'],
        markOnlineOnConnect: false,
        syncFullHistory: false
    });

    sock.ev.on('creds.update', saveCreds);

    sock.ev.on('connection.update', (update) => {
        if (update.connection === 'open') {
            console.log('\n========== WHATSAPP CONNECTED ==========');
            console.log('Saved session restored successfully.');
            console.log('Waiting for FRESHPLATE TEST...');
        }

        if (update.qr) {
            console.log('Session requires pairing again.');
            console.log('Stop this script and run pair.mjs.');
        }

        if (update.connection === 'close') {
            const code =
                update.lastDisconnect?.error?.output?.statusCode;

            console.log('Connection closed. Code:', code);

            if (code === DisconnectReason.restartRequired) {
                setTimeout(() => {
                    start().catch(console.error);
                }, 1500);
            }
        }
    });

    sock.ev.on('messages.upsert', async ({ messages, type }) => {
        if (type !== 'notify') return;

        for (const msg of messages) {
            try {
                if (!msg.message || msg.key.fromMe) continue;

                const jid = msg.key.remoteJid;

                if (!jid) continue;

                if (
                    !jid.endsWith('@s.whatsapp.net') &&
                    !jid.endsWith('@lid')
                ) continue;

                const text =
                    msg.message.conversation ||
                    msg.message.extendedTextMessage?.text ||
                    '';

                if (text.trim().toUpperCase() !== 'FRESHPLATE TEST') {
                    continue;
                }

                const id = msg.key.id;

                if (!id || processed.has(id)) continue;

                processed.add(id);

                console.log('\n========== INCOMING MESSAGE ==========');
                console.log('Message: FRESHPLATE TEST');
                console.log('Incoming text test: SUCCESS');

                const reply =
                    'FreshPlate WhatsApp integration is working!\n\n' +
                    'Food Recognition and Nutritional Assessment\n\n' +
                    'This is an academic prototype connectivity test.';

                const started = Date.now();

                await sock.sendMessage(jid, {
                    text: reply
                });

                console.log('========== OUTGOING MESSAGE ==========');
                console.log('Reply submitted successfully.');
                console.log('Send time:', Date.now() - started, 'ms');
                console.log('Check WhatsApp for the reply.');
            } catch (error) {
                console.error('Message test failed:', error.message);
            }
        }
    });
}

start().catch((error) => {
    console.error('Startup failed:', error.message);
    process.exitCode = 1;
});
