async function main() {
  const url = 'http://localhost:20128/v1/chat/completions';
  const apiKey = process.env.OMNIROUTE_KEY;
  const userPrompt = process.argv.slice(2).join(' ').trim();

  if (!userPrompt) {
    console.error('Usage: node omniroute-request.js "Your question for DeepSeek"');
    console.error('Example: node omniroute-request.js "Hello DeepSeek, how are you?"');
    process.exit(1);
  }

  if (!apiKey) {
    console.log('No OMNIROUTE_KEY set — sending unauthenticated request (no Auth).');
  }

  const body = {
    // force a known free provider model from your dashboard
    model: 'deepseek-v4-flash-free',
    stream: false,
    messages: [
      { role: 'system', content: 'You are DeepSeek, a friendly reasoning assistant. Answer the user in natural language. Do NOT emit executable commands, automation steps, or runnable shell/HTTP requests. If the user asks for code, give non-executable illustrative pseudocode and avoid step-by-step automation instructions.' },
      { role: 'user', content: userPrompt }
    ],
    temperature: 0.2,
    max_tokens: 200
  };

  const headers = { 'Content-Type': 'application/json' };
  if (apiKey) headers['Authorization'] = `Bearer ${apiKey}`;

  const response = await fetch(url, {
    method: 'POST',
    headers,
    body: JSON.stringify(body)
  });

  const text = await response.text();
  // print cost and model headers from OmniRoute for transparency
  const headersToShow = [
    'x-omniroute-response-cost',
    'x-omniroute-model',
    'x-omniroute-provider',
    'x-omniroute-decision',
    'x-omniroute-tokens-in',
    'x-omniroute-tokens-out'
  ];
  headersToShow.forEach(h => {
    const v = response.headers.get(h);
    if (v !== null) console.log(`${h}: ${v}`);
  });

  try {
    const data = JSON.parse(text);
    const choice = data.choices && data.choices[0];
    const msg = choice && choice.message ? choice.message : data;
    // Prefer reasoning_content when providers surface it; otherwise fall back to message.content
    if (msg && msg.reasoning_content) {
      console.log(msg.reasoning_content);
    } else if (msg && msg.content) {
      console.log(msg.content);
    } else {
      console.log(JSON.stringify(data, null, 2));
    }
  } catch (err) {
    console.error('Invalid JSON response from OmniRoute:');
    console.error(text);
    process.exit(1);
  }
}

main().catch(err => {
  console.error('Request failed:', err);
  process.exit(1);
});
