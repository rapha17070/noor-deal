import { exec } from 'child_process';
import process from 'process';

const rawArgs = process.argv.slice(2);
const runMode = rawArgs.includes('--run') || rawArgs.includes('-r');
const args = rawArgs.filter(arg => arg !== '--run' && arg !== '-r');
const prompt = args.join(' ').trim();

if (!prompt) {
  console.error('Usage: node deepseek-chat-auto.js [--run] "Your question or automation request"');
  console.error('Example: node deepseek-chat-auto.js "Tell me what is in this folder"');
  console.error('Example: node deepseek-chat-auto.js --run "List files in the current folder"');
  process.exit(1);
}

const url = 'http://localhost:20128/v1/chat/completions';
const body = {
  model: 'deepseek-v4-flash-free',
  stream: false,
  messages: [
    {
      role: 'system',
      content: 'You are DeepSeek, a friendly local assistant. If the user asks for a normal question or greeting, respond in plain language with a short friendly answer. If the user asks for a task that can be solved with a single PowerShell command, respond with exactly one line: COMMAND: <command>. If the task cannot be solved with one command, respond with exactly one line: NO_COMMAND. Do not include any explanation, reasoning, or extra text.'
    },
    { role: 'user', content: 'Hello' },
    { role: 'assistant', content: 'Hello! How can I help you today?' },
    { role: 'user', content: prompt }
  ],
  temperature: 0.0,
  max_tokens: 200
};

async function main() {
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

  const normalizedAnswer = answer.trim();
  const noCommandMatch = /^NO_COMMAND\s*$/im.test(normalizedAnswer);
  let command = null;

  const exactCommandMatch = /^COMMAND:\s*(.+)$/im.exec(normalizedAnswer);
  if (exactCommandMatch && normalizedAnswer === `COMMAND: ${exactCommandMatch[1].trim()}`) {
    command = exactCommandMatch[1].trim();
  } else {
    const looseMatch = /COMMAND:\s*([A-Za-z][^\n\r]*)/i.exec(normalizedAnswer);
    if (looseMatch) {
      const rawCommand = looseMatch[1].trim();
      const cleaned = rawCommand.replace(/\s+Answer exactly.*$/i, '').replace(/\.$/, '').trim();
      if (/^[A-Za-z][-A-Za-z0-9_]*(\s|$)/.test(cleaned)) {
        command = cleaned;
      }
    }
  }

  const isValidCommand = command && /^[A-Za-z][-A-Za-z0-9_]*(\s|$)/.test(command);
  if (!isValidCommand) {
    command = null;
  }

  console.log('--- OmniRoute response ---');
  console.log('Model:', data.model || 'deepseek-v4-flash-free');
  console.log('Cost:', response.headers.get('x-omniroute-response-cost'));
  console.log('Provider:', response.headers.get('x-omniroute-provider'));
  console.log('Decision:', response.headers.get('x-omniroute-decision'));
  console.log('Tokens in:', response.headers.get('x-omniroute-tokens-in'));
  console.log('Tokens out:', response.headers.get('x-omniroute-tokens-out'));
  console.log();

  if (command) {
    console.log('Candidate command to execute:');
    console.log(command);
    if (!runMode) {
      console.log();
      console.log('Automation is disabled. Re-run with --run to execute this command.');
      process.exit(0);
    }

    console.log();
    console.log('Executing command...');
    exec(command, { shell: 'powershell.exe' }, (error, stdout, stderr) => {
      if (error) {
        console.error('Command failed with error:', error.message);
      }
      if (stdout) {
        console.log('--- STDOUT ---');
        console.log(stdout.trim());
      }
      if (stderr) {
        console.log('--- STDERR ---');
        console.log(stderr.trim());
      }
    });
    return;
  }

  if (noCommandMatch) {
    const message = noCommandMatch[1].trim();
    console.log('DeepSeek response:');
    console.log(message || 'No command available.');
    process.exit(0);
  }

  console.log('DeepSeek response:');
  console.log(answer.trim() || 'No response from model.');
}

main().catch(err => {
  console.error('Request failed:', err);
  process.exit(1);
});