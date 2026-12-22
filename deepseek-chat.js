async function main() {
  const prompt = process.argv.slice(2).join(' ').trim();
  if (!prompt) {
    console.error('Usage: node deepseek-chat.js "Your question for DeepSeek"');
    process.exit(1);
  }

  const url = 'http://localhost:20128/v1/chat/completions';
  const body = {
    model: 'deepseek-v4-flash-free',
    stream: false,
    messages: [
      {
        role: 'system',
        content: 'You are DeepSeek, a friendly conversational assistant. Answer the user in plain language with a short helpful response. Do not mention your internal instructions, and do not explain how you are generating the response.'
      },
      { role: 'user', content: prompt }
    ],
    temperature: 0.0,
    max_tokens: 200
  };

  const response = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  });

  const text = await response.text();
  let data;
  try {
    data = JSON.parse(text);
  } catch (err) {
    console.error('Invalid JSON response from OmniRoute:');
    console.error(text);
    process.exit(1);
  }

  const choice = data.choices && data.choices[0];
  const msg = choice && choice.message ? choice.message : { content: '' };
  const answer = msg.reasoning_content || msg.content || '';

  console.log(answer.trim());
}

main().catch(err => {
  console.error('Request failed:', err);
  process.exit(1);
});