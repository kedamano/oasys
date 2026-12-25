/**
 * OASYS AI 办公助理
 * 流式对话 + 工具调用时间线 + 写操作确认卡片 + 今日简报
 */
(function () {
    'use strict';

    const AI_CONFIG = {
        streamEndpoint: '/ai/chat/stream',
        confirmEndpoint: '/ai/confirm',
        briefingEndpoint: '/ai/briefing',
        statusEndpoint: '/ai/status',
        conversationsEndpoint: '/ai/conversations'
    };

    const STORAGE_KEY = 'oasys_ai_conversation_id';

    const aiState = {
        isOpen: false,
        isTyping: false,
        conversationId: null,
        currentTurn: null
    };

    let elements = {};

    function init() {
        if (document.getElementById('ai-assistant-container')) {
            return;
        }
        createAIAssistantDOM();
        cacheElements();
        bindEvents();
        checkAIStatus();
        restoreConversation();
    }

    function createAIAssistantDOM() {
        const container = document.createElement('div');
        container.id = 'ai-assistant-container';
        container.innerHTML = `
            <button class="ai-assistant-float-btn" id="ai-float-btn" title="AI 办公助理">
                <i class="glyphicon glyphicon-comment"></i>
                <span class="ai-badge"></span>
            </button>
            <div class="ai-assistant-chat" id="ai-chat-window">
                <div class="ai-chat-header">
                    <div class="ai-chat-header-left">
                        <div class="ai-chat-avatar">
                            <i class="glyphicon glyphicon-flash"></i>
                        </div>
                        <div class="ai-chat-title">
                            <h4>AI 办公助理</h4>
                            <span>查任务 · 看审批 · 发起申请</span>
                        </div>
                    </div>
                    <div class="ai-chat-header-actions">
                        <button id="ai-new-btn" title="新对话">
                            <i class="glyphicon glyphicon-plus"></i>
                        </button>
                        <button id="ai-close-btn" title="关闭">
                            <i class="glyphicon glyphicon-remove"></i>
                        </button>
                    </div>
                </div>
                <div class="ai-config-warning" id="ai-config-warning" style="display:none;">
                    <i class="glyphicon glyphicon-warning-sign"></i>
                    AI 服务未配置：请设置环境变量 ZHIPU_API_KEY 后重启应用。今日简报仍可使用规则版。
                </div>
                <div class="ai-chat-messages" id="ai-messages"></div>
                <div class="ai-chat-input-area">
                    <div class="ai-chat-input-wrapper">
                        <textarea class="ai-chat-input" id="ai-input" placeholder="试试：帮我请明天上午的假 / 我有哪些待办任务？" rows="1" maxlength="2000"></textarea>
                        <button class="ai-chat-send-btn" id="ai-send-btn" disabled>
                            <i class="glyphicon glyphicon-send"></i>
                        </button>
                    </div>
                    <div class="ai-input-tips">按 Enter 发送，Shift + Enter 换行</div>
                </div>
            </div>
        `;
        document.body.appendChild(container);
    }

    function cacheElements() {
        elements = {
            floatBtn: document.getElementById('ai-float-btn'),
            chatWindow: document.getElementById('ai-chat-window'),
            messages: document.getElementById('ai-messages'),
            input: document.getElementById('ai-input'),
            sendBtn: document.getElementById('ai-send-btn'),
            closeBtn: document.getElementById('ai-close-btn'),
            newBtn: document.getElementById('ai-new-btn'),
            warning: document.getElementById('ai-config-warning')
        };
    }

    function bindEvents() {
        elements.floatBtn.addEventListener('click', toggleChat);
        elements.closeBtn.addEventListener('click', closeChat);
        elements.newBtn.addEventListener('click', newConversation);
        elements.sendBtn.addEventListener('click', function () {
            sendMessage(elements.input.value);
        });
        elements.input.addEventListener('input', handleInput);
        elements.input.addEventListener('keydown', handleKeyDown);
        document.addEventListener('click', function (e) {
            if (aiState.isOpen && !elements.chatWindow.contains(e.target) && !elements.floatBtn.contains(e.target)) {
                closeChat();
            }
        });
    }

    function toggleChat() {
        if (aiState.isOpen) {
            closeChat();
        } else {
            openChat();
        }
    }

    function openChat() {
        elements.chatWindow.classList.add('active');
        aiState.isOpen = true;
        if (!elements.messages.children.length) {
            renderWelcome();
        }
        elements.input.focus();
        scrollToBottom();
    }

    function closeChat() {
        elements.chatWindow.classList.remove('active');
        aiState.isOpen = false;
    }

    function handleInput() {
        const value = elements.input.value.trim();
        elements.sendBtn.disabled = value.length === 0 || aiState.isTyping;
        elements.input.style.height = 'auto';
        elements.input.style.height = Math.min(elements.input.scrollHeight, 100) + 'px';
    }

    function handleKeyDown(e) {
        if (e.key === 'Enter' && !e.shiftKey) {
            e.preventDefault();
            if (!elements.sendBtn.disabled) {
                sendMessage(elements.input.value);
            }
        }
    }

    function renderWelcome() {
        elements.messages.innerHTML = `
            <div class="ai-welcome-message">
                <h5>你好，我是 OASYS AI 办公助理</h5>
                <p>我可以直接读取你的任务、日程、考勤、审批和通知，也能帮你发起请假、报销、任务和日程——写操作会先请你确认。</p>
                <div class="ai-quick-actions">
                    <button class="ai-quick-action-btn" data-action="briefing">今日简报</button>
                    <button class="ai-quick-action-btn" data-question="我有哪些待办任务？">我的待办</button>
                    <button class="ai-quick-action-btn" data-question="待我审批的有哪些？">待我审批</button>
                    <button class="ai-quick-action-btn" data-question="帮我请明天上午的假，事由是个人事务">请假申请</button>
                    <button class="ai-quick-action-btn" data-question="查一下我本月的考勤情况">本月考勤</button>
                </div>
            </div>
        `;
        bindQuickActions();
    }

    function bindQuickActions() {
        elements.messages.querySelectorAll('.ai-quick-action-btn').forEach(function (btn) {
            btn.addEventListener('click', function () {
                const action = this.getAttribute('data-action');
                if (action === 'briefing') {
                    requestBriefing();
                    return;
                }
                const question = this.getAttribute('data-question');
                elements.input.value = question;
                handleInput();
                sendMessage(question);
            });
        });
    }

    function setTyping(typing) {
        aiState.isTyping = typing;
        elements.sendBtn.disabled = typing || elements.input.value.trim().length === 0;
    }

    function sendMessage(text) {
        const message = (text || '').trim();
        if (!message || aiState.isTyping) {
            return;
        }
        if (elements.messages.querySelector('.ai-welcome-message')) {
            elements.messages.innerHTML = '';
        }
        addUserMessage(message);
        elements.input.value = '';
        elements.input.style.height = 'auto';
        setTyping(true);
        const turn = createAssistantTurn();
        aiState.currentTurn = turn;
        streamChat(message, turn);
    }

    function addUserMessage(content) {
        const div = document.createElement('div');
        div.className = 'ai-message user';
        div.innerHTML = `
            <div class="ai-message-avatar" title="我"><i class="glyphicon glyphicon-user"></i></div>
            <div class="ai-message-wrapper">
                <div class="ai-message-content"></div>
                <div class="ai-message-time">${currentTime()}</div>
            </div>
        `;
        div.querySelector('.ai-message-content').textContent = content;
        elements.messages.appendChild(div);
        scrollToBottom();
    }

    function createAssistantTurn() {
        const div = document.createElement('div');
        div.className = 'ai-message assistant ai-turn';
        div.innerHTML = `
            <div class="ai-message-avatar" title="AI"><i class="glyphicon glyphicon-flash"></i></div>
            <div class="ai-message-wrapper">
                <div class="ai-status-line"><span class="ai-status-dot"></span><span class="ai-status-text">正在连接...</span></div>
                <div class="ai-tool-timeline"></div>
                <div class="ai-message-content ai-stream-content" style="display:none;"></div>
                <div class="ai-confirm-slot"></div>
                <div class="ai-message-time">${currentTime()}</div>
            </div>
        `;
        elements.messages.appendChild(div);
        scrollToBottom();
        return {
            el: div,
            statusEl: div.querySelector('.ai-status-line'),
            statusText: div.querySelector('.ai-status-text'),
            timelineEl: div.querySelector('.ai-tool-timeline'),
            contentEl: div.querySelector('.ai-stream-content'),
            confirmSlot: div.querySelector('.ai-confirm-slot'),
            buffer: '',
            hasContent: false
        };
    }

    function setStatus(turn, text) {
        if (!turn) return;
        if (!text) {
            turn.statusEl.style.display = 'none';
            return;
        }
        turn.statusEl.style.display = 'flex';
        turn.statusText.textContent = text;
    }

    function streamChat(message, turn) {
        fetch(AI_CONFIG.streamEndpoint, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ message: message, conversationId: aiState.conversationId })
        }).then(function (response) {
            if (!response.ok || !response.body) {
                throw new Error('请求失败（' + response.status + '）');
            }
            const reader = response.body.getReader();
            const decoder = new TextDecoder('utf-8');
            let buffer = '';

            function processBuffer() {
                let idx;
                while ((idx = buffer.indexOf('\n\n')) !== -1) {
                    const raw = buffer.slice(0, idx);
                    buffer = buffer.slice(idx + 2);
                    let event = 'message';
                    const dataLines = [];
                    raw.split('\n').forEach(function (line) {
                        if (line.indexOf('event:') === 0) {
                            event = line.slice(6).trim();
                        } else if (line.indexOf('data:') === 0) {
                            dataLines.push(line.slice(5).trim());
                        }
                    });
                    if (dataLines.length) {
                        let payload;
                        try {
                            payload = JSON.parse(dataLines.join('\n'));
                        } catch (e) {
                            payload = { raw: dataLines.join('\n') };
                        }
                        handleEvent(event, payload, turn);
                    }
                }
            }

            function pump() {
                return reader.read().then(function (result) {
                    if (result.done) {
                        processBuffer();
                        finishTurn(turn);
                        return;
                    }
                    buffer += decoder.decode(result.value, { stream: true });
                    buffer = buffer.replace(/\r\n/g, '\n');
                    processBuffer();
                    return pump();
                });
            }
            return pump();
        }).catch(function (error) {
            console.error('AI 请求失败:', error);
            setStatus(turn, '');
            showError(turn, '请求失败：' + error.message);
            finishTurn(turn);
        });
    }

    function handleEvent(event, payload, turn) {
        switch (event) {
            case 'meta':
                if (payload.conversationId) {
                    aiState.conversationId = payload.conversationId;
                    try { sessionStorage.setItem(STORAGE_KEY, String(payload.conversationId)); } catch (e) { /* ignore */ }
                }
                break;
            case 'status':
                setStatus(turn, payload.text || '处理中...');
                break;
            case 'tool_call':
                setStatus(turn, '正在调用工具...');
                addToolChip(turn, payload);
                break;
            case 'tool_result':
                updateToolChip(turn, payload);
                break;
            case 'confirmation':
                setStatus(turn, '');
                markLastChipWaiting(turn);
                addConfirmCard(turn, payload);
                break;
            case 'delta':
                if (payload.content) {
                    turn.buffer += payload.content;
                    turn.hasContent = true;
                    turn.contentEl.style.display = 'block';
                    turn.contentEl.innerHTML = renderMarkdown(turn.buffer);
                    scrollToBottom();
                }
                break;
            case 'message':
                turn.buffer = payload.content || '';
                turn.hasContent = true;
                turn.contentEl.style.display = 'block';
                turn.contentEl.innerHTML = renderMarkdown(turn.buffer);
                scrollToBottom();
                break;
            case 'error':
                setStatus(turn, '');
                showError(turn, payload.message || '服务异常');
                break;
            case 'done':
                if (payload.conversationId) {
                    aiState.conversationId = payload.conversationId;
                }
                if (payload.pending) {
                    setStatus(turn, '等待你确认上面的操作');
                } else {
                    setStatus(turn, '');
                }
                break;
            default:
                break;
        }
    }

    function finishTurn(turn) {
        if (turn && turn.statusEl && turn.statusEl.style.display !== 'none' && !turn.confirmSlot.children.length) {
            setStatus(turn, '');
        }
        if (!turn || (!turn.hasContent && !turn.confirmSlot.children.length && !turn.timelineEl.children.length)) {
            if (turn) {
                showError(turn, '没有收到回复，请稍后重试');
            }
        }
        setTyping(false);
        scrollToBottom();
    }

    function addToolChip(turn, payload) {
        const chip = document.createElement('div');
        chip.className = 'ai-tool-chip running';
        chip.setAttribute('data-call-id', payload.id || '');
        chip.innerHTML = `
            <span class="ai-tool-icon"><i class="glyphicon glyphicon-cog"></i></span>
            <span class="ai-tool-label"></span>
            <span class="ai-tool-state">执行中...</span>
        `;
        chip.querySelector('.ai-tool-label').textContent = payload.label || payload.name || '工具';
        turn.timelineEl.appendChild(chip);
        scrollToBottom();
    }

    function updateToolChip(turn, payload) {
        const chips = turn.timelineEl.querySelectorAll('.ai-tool-chip');
        let chip = null;
        for (let i = chips.length - 1; i >= 0; i--) {
            if (chips[i].getAttribute('data-call-id') === (payload.id || '')) {
                chip = chips[i];
                break;
            }
        }
        if (!chip && chips.length) {
            chip = chips[chips.length - 1];
        }
        if (!chip) {
            return;
        }
        chip.classList.remove('running');
        chip.classList.add(payload.success ? 'success' : 'error');
        const icon = chip.querySelector('.ai-tool-icon i');
        icon.className = payload.success ? 'glyphicon glyphicon-ok' : 'glyphicon glyphicon-remove';
        const state = chip.querySelector('.ai-tool-state');
        const summary = payload.summary || (payload.success ? '完成' : '失败');
        state.textContent = summary.length > 60 ? summary.slice(0, 60) + '...' : summary;
        scrollToBottom();
    }

    function markLastChipWaiting(turn) {
        const chips = turn.timelineEl.querySelectorAll('.ai-tool-chip.running');
        if (!chips.length) {
            return;
        }
        const chip = chips[chips.length - 1];
        chip.classList.remove('running');
        chip.classList.add('waiting');
        chip.querySelector('.ai-tool-icon i').className = 'glyphicon glyphicon-time';
        chip.querySelector('.ai-tool-state').textContent = '等待确认';
    }

    function resolveChip(turn, result) {
        const chip = turn.timelineEl.querySelector('.ai-tool-chip.waiting');
        if (!chip) {
            return;
        }
        chip.classList.remove('waiting');
        if (result.cancelled) {
            chip.classList.add('cancelled');
            chip.querySelector('.ai-tool-icon i').className = 'glyphicon glyphicon-ban-circle';
            chip.querySelector('.ai-tool-state').textContent = '已取消';
            return;
        }
        const ok = !!result.success;
        chip.classList.add(ok ? 'success' : 'error');
        chip.querySelector('.ai-tool-icon i').className = ok ? 'glyphicon glyphicon-ok' : 'glyphicon glyphicon-remove';
        const text = result.summary || result.error || (ok ? '完成' : '失败');
        chip.querySelector('.ai-tool-state').textContent = text.length > 60 ? text.slice(0, 60) + '...' : text;
    }

    function addConfirmCard(turn, payload) {
        const card = document.createElement('div');
        card.className = 'ai-confirm-card';
        card.setAttribute('data-action-id', payload.actionId);
        card.innerHTML = `
            <div class="ai-confirm-title"><i class="glyphicon glyphicon-alert"></i> 需要你确认后才会执行</div>
            <div class="ai-confirm-summary"></div>
            <div class="ai-confirm-actions">
                <button class="ai-confirm-btn ai-confirm-ok">确认执行</button>
                <button class="ai-confirm-btn ai-confirm-cancel">取消</button>
            </div>
        `;
        card.querySelector('.ai-confirm-summary').textContent = payload.summary || payload.label || '执行该操作';
        card.querySelector('.ai-confirm-ok').addEventListener('click', function () {
            resolveConfirm(turn, card, payload.actionId, true);
        });
        card.querySelector('.ai-confirm-cancel').addEventListener('click', function () {
            resolveConfirm(turn, card, payload.actionId, false);
        });
        turn.confirmSlot.appendChild(card);
        scrollToBottom();
    }

    function resolveConfirm(turn, card, actionId, confirmed) {
        const buttons = card.querySelectorAll('.ai-confirm-btn');
        buttons.forEach(function (b) { b.disabled = true; });
        const actions = card.querySelector('.ai-confirm-actions');
        actions.innerHTML = '<span class="ai-confirm-pending">' + (confirmed ? '正在执行...' : '正在取消...') + '</span>';

        fetch(AI_CONFIG.confirmEndpoint, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ actionId: actionId, confirmed: confirmed })
        }).then(function (response) {
            return response.json();
        }).then(function (data) {
            card.classList.add('resolved');
            if (!data.success) {
                actions.innerHTML = '<span class="ai-confirm-result error">' + escapeHtml(data.message || '操作失败') + '</span>';
                return;
            }
            const result = data.result || {};
            resolveChip(turn, result);
            if (result.cancelled) {
                actions.innerHTML = '<span class="ai-confirm-result cancelled">已取消，不会执行任何操作</span>';
            } else if (result.success) {
                actions.innerHTML = '<span class="ai-confirm-result success"><i class="glyphicon glyphicon-ok"></i> ' + escapeHtml(result.summary || '执行成功') + '</span>';
            } else {
                actions.innerHTML = '<span class="ai-confirm-result error"><i class="glyphicon glyphicon-remove"></i> ' + escapeHtml(result.error || result.summary || '执行失败') + '</span>';
            }
            if (data.content) {
                turn.buffer = data.content;
                turn.hasContent = true;
                turn.contentEl.style.display = 'block';
                turn.contentEl.innerHTML = renderMarkdown(data.content);
            }
            setStatus(turn, '');
            scrollToBottom();
        }).catch(function (error) {
            actions.innerHTML = '<span class="ai-confirm-result error">请求失败：' + escapeHtml(error.message) + '</span>';
        });
    }

    function requestBriefing() {
        if (aiState.isTyping) {
            return;
        }
        if (elements.messages.querySelector('.ai-welcome-message')) {
            elements.messages.innerHTML = '';
        }
        addUserMessage('生成今日工作简报');
        setTyping(true);
        const turn = createAssistantTurn();
        setStatus(turn, '正在汇总今日任务、审批、日程、通知与考勤...');
        fetch(AI_CONFIG.briefingEndpoint).then(function (response) {
            return response.json();
        }).then(function (data) {
            setStatus(turn, '');
            if (!data || !data.summary) {
                showError(turn, (data && data.message) || '生成简报失败');
                return;
            }
            turn.buffer = data.summary;
            turn.hasContent = true;
            turn.contentEl.style.display = 'block';
            turn.contentEl.innerHTML = renderMarkdown(data.summary);
            if (data.generatedBy === 'rule') {
                const note = document.createElement('div');
                note.className = 'ai-briefing-note';
                note.textContent = '规则版简报（配置 AI 服务后由大模型生成）';
                turn.confirmSlot.appendChild(note);
            }
            scrollToBottom();
        }).catch(function (error) {
            setStatus(turn, '');
            showError(turn, '生成简报失败：' + error.message);
        }).finally(function () {
            setTyping(false);
        });
    }

    function showError(turn, message) {
        if (!turn) {
            return;
        }
        turn.hasContent = true;
        turn.contentEl.style.display = 'block';
        turn.contentEl.classList.add('ai-error-content');
        turn.contentEl.innerHTML = '<i class="glyphicon glyphicon-warning-sign"></i> ' + escapeHtml(message);
        scrollToBottom();
    }

    function newConversation() {
        if (aiState.conversationId) {
            fetch(AI_CONFIG.conversationsEndpoint + '/' + aiState.conversationId, { method: 'DELETE' }).catch(function () { /* ignore */ });
        }
        aiState.conversationId = null;
        aiState.currentTurn = null;
        try { sessionStorage.removeItem(STORAGE_KEY); } catch (e) { /* ignore */ }
        elements.messages.innerHTML = '';
        renderWelcome();
        setTyping(false);
    }

    function restoreConversation() {
        let id = null;
        try { id = sessionStorage.getItem(STORAGE_KEY); } catch (e) { /* ignore */ }
        if (!id) {
            return;
        }
        aiState.conversationId = id;
        fetch(AI_CONFIG.conversationsEndpoint + '/' + id + '/messages').then(function (response) {
            return response.json();
        }).then(function (data) {
            if (!data.success || !data.messages || !data.messages.length) {
                aiState.conversationId = null;
                return;
            }
            elements.messages.innerHTML = '';
            data.messages.forEach(function (m) {
                if (m.role === 'user') {
                    addUserMessage(m.content);
                } else {
                    const turn = createAssistantTurn();
                    setStatus(turn, '');
                    turn.buffer = m.content || '';
                    turn.hasContent = true;
                    turn.contentEl.style.display = 'block';
                    turn.contentEl.innerHTML = renderMarkdown(turn.buffer);
                }
            });
            scrollToBottom();
        }).catch(function () { /* ignore */ });
    }

    function checkAIStatus() {
        fetch(AI_CONFIG.statusEndpoint).then(function (response) {
            return response.json();
        }).then(function (data) {
            if (!data.success) {
                elements.warning.style.display = 'block';
            }
        }).catch(function () { /* ignore */ });
    }

    function currentTime() {
        return new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' });
    }

    function scrollToBottom() {
        elements.messages.scrollTop = elements.messages.scrollHeight;
    }

    function escapeHtml(text) {
        return String(text == null ? '' : text)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;');
    }

    function renderMarkdown(text) {
        if (!text) {
            return '';
        }
        let source = String(text).replace(/\r\n/g, '\n');
        const codeBlocks = [];
        source = source.replace(/```([\s\S]*?)```/g, function (match, code) {
            const token = '@@CODEBLOCK' + codeBlocks.length + '@@';
            codeBlocks.push('<pre><code>' + escapeHtml(code.replace(/^\n/, '')) + '</code></pre>');
            return token;
        });

        const lines = source.split('\n');
        const html = [];
        let listType = null;
        let paragraph = [];

        function flushParagraph() {
            if (paragraph.length) {
                html.push('<p>' + formatInline(paragraph.join('<br>')) + '</p>');
                paragraph = [];
            }
        }
        function closeList() {
            if (listType) {
                html.push('</' + listType + '>');
                listType = null;
            }
        }

        lines.forEach(function (line) {
            const trimmed = line.trim();
            if (!trimmed) {
                flushParagraph();
                closeList();
                return;
            }
            const codeMatch = trimmed.match(/^@@CODEBLOCK(\d+)@@$/);
            if (codeMatch) {
                flushParagraph();
                closeList();
                html.push(codeBlocks[Number(codeMatch[1])]);
                return;
            }
            const heading = trimmed.match(/^(#{1,4})\s+(.*)$/);
            if (heading) {
                flushParagraph();
                closeList();
                html.push('<div class="ai-md-heading">' + formatInline(heading[2]) + '</div>');
                return;
            }
            const ul = trimmed.match(/^[-*]\s+(.*)$/);
            if (ul) {
                flushParagraph();
                if (listType !== 'ul') {
                    closeList();
                    html.push('<ul>');
                    listType = 'ul';
                }
                html.push('<li>' + formatInline(ul[1]) + '</li>');
                return;
            }
            const ol = trimmed.match(/^\d+[.)]\s+(.*)$/);
            if (ol) {
                flushParagraph();
                if (listType !== 'ol') {
                    closeList();
                    html.push('<ol>');
                    listType = 'ol';
                }
                html.push('<li>' + formatInline(ol[1]) + '</li>');
                return;
            }
            closeList();
            paragraph.push(trimmed);
        });
        flushParagraph();
        closeList();
        return html.join('');
    }

    function formatInline(text) {
        let out = escapeHtml(text);
        out = out.replace(/`([^`]+)`/g, '<code>$1</code>');
        out = out.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
        out = out.replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g, '<a href="$2" target="_blank" rel="noopener">$1</a>');
        out = out.replace(/(https?:\/\/[^\s<]+)/g, function (url) {
            if (url.indexOf('href=') !== -1) {
                return url;
            }
            return '<a href="' + url + '" target="_blank" rel="noopener">' + url + '</a>';
        });
        return out;
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }

    window.OASYS_AI = {
        open: openChat,
        close: closeChat,
        toggle: toggleChat,
        send: function (message) {
            openChat();
            elements.input.value = message;
            handleInput();
            sendMessage(message);
        },
        briefing: function () {
            openChat();
            requestBriefing();
        }
    };
})();
