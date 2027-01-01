(() => {
  const label = key => window.LanEditI18n.t(key);
  const element = id => document.getElementById(id);
  const status = value => { element('agent-status').textContent = value; };
  function configuration() {
    const url = location.origin + '/mcp';
    const http = location.origin + '/api/agent/v1/';
    const client = element('agent-client').value;
    if (client === 'json') {
      element('agent-config').textContent = JSON.stringify({ mcpServers: { qingyu: { url, headers: { Authorization: 'Bearer <TOKEN>' } } } }, null, 2);
      return;
    }
    if (client === 'codex') {
      element('agent-config').textContent = ['[mcp_servers.qingyu]', `url = "${url}"`, 'bearer_token_env_var = "QINGYU_AGENT_TOKEN"', '',
        `codex mcp add qingyu --url ${url} --bearer-token-env-var QINGYU_AGENT_TOKEN`].join(String.fromCharCode(10));
      return;
    }
    element('agent-config').textContent = ['Transport: Streamable HTTP', `MCP URL: ${url}`, 'Header: Authorization: Bearer <TOKEN>', `HTTP API: ${http}`,
      `API schema: ${http}openapi.json`].join(String.fromCharCode(10));
  }
  async function request(path, body) {
    const response = await fetch('/api/agent/v1/manage/' + path, {
      method: body ? 'POST' : 'GET',
      headers: { Authorization: 'Bearer ' + sessionStorage.getItem('lanEditToken'), 'Content-Type': 'application/json' },
      ...(body ? { body: JSON.stringify(body) } : {}),
    });
    const data = await response.json();
    if (!response.ok) throw new Error(data.error || String(response.status));
    return data;
  }
  function button(text, action) {
    const node = document.createElement('button');
    node.type = 'button'; node.className = 'btn btn-outline'; node.textContent = text;
    node.addEventListener('click', () => action().catch(error => status(error.message)));
    return node;
  }
  async function refresh() {
    const data = await request('connections');
    const list = element('agent-connections'); list.replaceChildren();
    for (const grant of data.connections) {
      const row = document.createElement('div');
      const text = document.createElement('p');
      text.textContent = `${grant.name} · ${label('agent' + grant.mode[0].toUpperCase() + grant.mode.slice(1))} · ${grant.approved ? label('agentActive') : label('agentPending')} · ${new Date(grant.expiresAt).toLocaleTimeString()}`;
      row.append(text, button(label('agentRevoke'), async () => { await request('revoke', { id: grant.id }); await refresh(); }));
      list.append(row);
    }
    const operations = element('agent-operations'); operations.replaceChildren();
    for (const operation of data.operations) {
      const row = document.createElement('div'); const preview = document.createElement('pre');
      preview.className = 'import-result-log'; preview.textContent = operation.id;
      let reviewed = false;
      row.append(preview, button(label('agentPreview'), async () => {
        const result = await request('operation', { id: operation.id }); preview.textContent = JSON.stringify(result, null, 2);
        reviewed = true;
      }), button(label('agentApply'), async () => {
        if (!reviewed) { const result = await request('operation', { id: operation.id }); preview.textContent = JSON.stringify(result, null, 2); reviewed = true; return; }
        if (!window.confirm(label('agentApplyNotice'))) return;
        const result = await request('apply', { id: operation.id }); preview.textContent = JSON.stringify(result, null, 2);
      }), button(label('agentUndo'), async () => {
        if (!window.confirm(label('agentUndo'))) return;
        preview.textContent = JSON.stringify(await request('undo', { id: operation.id }), null, 2);
      }));
      operations.append(row);
    }
  }
  element('agent-create').addEventListener('click', async () => {
    try {
      const result = await request('connections', { name: element('agent-name').value, mode: element('agent-mode').value });
      element('agent-token').value = result.token;
      configuration();
      status(result.approved ? label('agentActive') : label('agentPending'));
      await refresh();
    } catch (error) { status(error.message); }
  });
  element('agent-copy-token').addEventListener('click', async () => {
    const token = element('agent-token').value;
    if (!token) return;
    try {
      await navigator.clipboard.writeText(token); status(label('agentCopied'));
    } catch {
      element('agent-token').type = 'text'; element('agent-token').select(); status(label('agentManualCopy'));
    }
  });
  element('agent-refresh').addEventListener('click', () => refresh().catch(error => status(error.message)));
  element('agent-client').addEventListener('change', configuration);
  configuration();
})();
