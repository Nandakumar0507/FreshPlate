import makeWASocket, {
    useMultiFileAuthState,
    DisconnectReason
} from '@whiskeysockets/baileys';

import pino from 'pino';
import qrcode from 'qrcode-terminal';

async function connectWhatsApp() {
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
        const {
            connection,
            lastDisconnect,
            qr
        } = update;

        if (qr) {
            console.log('\n========== SCAN QR CODE ==========\n');

            qrcode.generate(qr, { small: true });

            console.log('\nOpen WhatsApp on your test phone.');
            console.log('Go to Linked Devices > Link a Device.');
            console.log('Scan the QR code above.\n');
        }

        if (connection === 'open') {
            console.log('\n========== WHATSAPP CONNECTED ==========');
            console.log('FreshPlate pairing: SUCCESS');
            console.log('Session credentials saved locally.');
            console.log('Press Ctrl+C to stop the connection.');
        }

        if (connection === 'close') {
            const code =
                lastDisconnect?.error?.output?.statusCode;

            console.log('Connection closed. Code:', code);

            if (code === DisconnectReason.restartRequired) {
                console.log('Restarting connection after pairing...');
                setTimeout(() => {
                    connectWhatsApp().catch(console.error);
                }, 1500);
            } else if (code === DisconnectReason.loggedOut) {
                console.log('WhatsApp session logged out.');
                console.log('Pairing must be performed again.');
            } else {
                console.log('Connection stopped.');
                console.log('Check the error and restart manually.');
            }
        }
    });
}

connectWhatsApp().catch((error) => {
    console.error('Connection failed:', error.message);
    process.exitCode = 1;
});
