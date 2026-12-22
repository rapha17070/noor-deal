import { exec } from 'child_process';
import process from 'process';

const rawArgs = process.argv.slice(2);
const execute = rawArgs.includes('--execute') || rawArgs.includes('-e');
const args = rawArgs.filter(arg => arg !== '--execute' && arg !== '-e');
const prompt = args.join(' ') || process.env.OMNIROUTE_TASK;
if (!prompt) {
  console.error('Usage: node omniroute-automation.js "your task here"');
  console.error('Use --execute or set ALLOW_AUTOMATION=1 to run commands.');
  console.error('If you want to run a direct command, prefix it with COMMAND:');
  process.exit(1);
}

const explicitCommand = prompt.match(/^COMMAND:\s*(.*)$/i);
const url = 'http://localhost:20128/v1/chat/completions';
const body = {
  model: 'deepseek-v4-flash-free',
  stream: false,
  messages: [
    {
      role: 'system',
      content: 'You are a local automation assistant. If the user input is already a valid PowerShell command or can be solved with a single PowerShell command, respond with that command only. If you cannot, respond with exactly NO_COMMAND and no other text. Do not add any explanation, reasoning, quotes, or code fences.'
    },
    { role: 'user', content: prompt }
  ],
  temperature: 0.0,
  max_tokens: 150
};

function extractCommand(text) {
  const codeFenceMatch = /```(?:powershell|pwsh|bash|sh|cmd)?\s*([\s\S]*?)```/i.exec(text);
  const candidate = codeFenceMatch ? codeFenceMatch[1].trim() : text.trim();
  const lines = candidate.split(/\r?\n/).map(line => line.trim()).filter(Boolean);
  if (lines.length === 0) return null;
  if (candidate.toUpperCase().includes('NO_COMMAND')) return null;
  const commandPrefix = /^COMMAND:\s*(.*)$/i.exec(lines[0]);
  if (commandPrefix && commandPrefix[1]) return commandPrefix[1].trim();
  if (lines.length === 1) return lines[0];
  // Prefer the first non-explanatory line and avoid instructional text.
  const candidateCommand = lines.find(line => !/^(if|then|so|in|the|please|use|command|no_command|no command|respond|output|write)/i.test(line) && !/[.:]$/.test(line));
  return candidateCommand || lines[0];
}

(async () => {
  const response = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  });

  const text = await response.text();
  let json;
  try {
    json = JSON.parse(text);
  } catch (err) {
    console.error('Invalid JSON response from OmniRoute:');
    console.error(text);
    process.exit(1);
  }

  const explicitCommand = prompt.match(/^COMMAND:\s*(.*)$/i);
  const assistantText = explicitCommand ? explicitCommand[1].trim() : (json.choices && json.choices[0] && json.choices[0].message ? (json.choices[0].message.reasoning_content || json.choices[0].message.content || '') : '');
  const command = explicitCommand ? explicitCommand[1].trim() : extractCommand(assistantText);

  console.log('--- OmniRoute response ---');
  console.log('Model:', json.model || 'unknown');
  console.log('Cost:', response.headers.get('x-omniroute-response-cost'));
  console.log('Provider:', response.headers.get('x-omniroute-provider'));
  console.log('Decision:', response.headers.get('x-omniroute-decision'));
  console.log('Tokens in:', response.headers.get('x-omniroute-tokens-in'));
  console.log('Tokens out:', response.headers.get('x-omniroute-tokens-out'));
  console.log();

  if (!command) {
    console.log('No executable command found. Model reasoning output:');
    console.log(assistantText);
    process.exit(0);
  }

  console.log('Candidate command to execute:');
  console.log(command);

  if (!execute && process.env.ALLOW_AUTOMATION !== '1') {
    console.log();
    console.log('Automation is disabled. Use --execute or set ALLOW_AUTOMATION=1 to execute commands.');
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
})();
