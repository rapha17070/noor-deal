n8n UI Automation for OmniRoute

Overview
- This guide creates an n8n workflow (no CLI) that periodically calls your local OmniRoute router, forces the free model `deepseek-v4-flash-free`, requests `stream:false`, and saves the reasoning-only output and OmniRoute headers to a file.

Steps (in n8n editor)
1. Open n8n at http://localhost:5678 and log in.
2. Create a new workflow.

3. Add a "Cron" trigger node
   - Set how often you want the assistant run (e.g., every 15 minutes).

4. Add an "HTTP Request" node
   - Method: POST
   - URL: http://localhost:20128/v1/chat/completions
   - Response Format: JSON
   - Send Body: Raw / JSON
   - Body (paste as JSON):
{
  "model": "deepseek-v4-flash-free",
  "stream": false,
  "messages": [
    { "role": "system", "content": "You are a reasoning assistant. Do NOT emit executable commands or runnable automation. Provide high-level non-actionable reasoning only." },
    { "role": "user", "content": "{{$json[\"prompt\"] || \"Please provide a short reasoning summary.\"}}" }
  ],
  "max_tokens": 200
}

   - Headers: Content-Type: application/json
   - If you use auth, add Authorization: Bearer <YOUR_KEY>

5. (Optional) Add a "Set" node to prepare file name or metadata
   - Example: Add `fileName` = `omni-{{$now.toISOString().slice(0,19).replace(/:|T/g,'-')}}.json`

6. Add a "Write Binary File" or "Write File" node
   - If using "Write File": set `File Name` to the expression from the Set node and `Data` to `{{$json}}` (or `{{$node["HTTP Request"].json}}`)
   - This will save the response JSON to n8n's container filesystem (if running in Docker) or local disk when n8n runs locally.

7. Connect nodes: Cron -> HTTP Request -> Write File.

8. Activate the workflow.

What the workflow does
- Calls OmniRoute on schedule, receives JSON response and headers, and writes the response to disk.
- The `system` prompt instructs the model to only provide reasoning and avoid automation; the saved file contains the reasoning text and provider/cost headers to help you audit calls.

Notes & troubleshooting
- If your n8n runs in Docker, files are saved inside the container; configure a volume to persist them to the host disk.
- If you want notifications instead of files, add an "Email" or "Telegram" node instead of Write File.
- To test manually in the editor, run the workflow once with Cron's "Execute Node".

If you want, I can also:
- Create and export a ready-to-import n8n workflow JSON file in this repo.
- Add a small web UI that posts prompts to OmniRoute and shows the reasoning output.

Tell me which option you prefer and I'll proceed.