const BASE = 'http://127.0.0.1:8765';

async function test() {
    const health = await fetch(`${BASE}/health`, {
        signal: AbortSignal.timeout(10000)
    });

    if (!health.ok) {
        throw new Error(`Health HTTP ${health.status}`);
    }

    console.log('Backend health:', await health.json());

    const response = await fetch(`${BASE}/message`, {
        method: 'POST',
        headers: {
            'Content-Type': 'application/json'
        },
        body: JSON.stringify({
            sender: 'freshplate-local-test',
            text: 'HELP'
        }),
        signal: AbortSignal.timeout(10000)
    });

    if (!response.ok) {
        throw new Error(`Message HTTP ${response.status}`);
    }

    const result = await response.json();

    console.log('Backend response:');
    console.log(JSON.stringify(result, null, 2));

    if (!JSON.stringify(result).includes('FreshPlate')) {
        throw new Error('Unexpected backend response');
    }

    console.log('Node.js to Python communication: SUCCESS');
}

test().catch(error => {
    console.error(error.message);
    process.exitCode = 1;
});
