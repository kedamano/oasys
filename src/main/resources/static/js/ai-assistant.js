/**
 * OASYS AI助手 JavaScript
 * 提供智能对话功能
 */

(function() {
    'use strict';

    // AI助手配置
    const AI_CONFIG = {
        apiEndpoint: '/ai/chat',
        clearEndpoint: '/ai/clear',
        statusEndpoint: '/ai/status',
        maxRetries: 3,
        retryDelay: 1000
    };

    // AI助手状态
    let aiState = {
        isOpen: false,
        isTyping: false,
        conversationId: null,
        messageHistory: [],
        retryCount: 0
    };

    // DOM元素缓存
    let elements = {};

    /**
     * 初始化AI助手
     */
    function init() {
        // 检查是否已存在AI助手
        if (document.getElementById('ai-assistant-container')) {
            return;
        }

        // 创建AI助手DOM结构
        createAIAssistantDOM();
        
        // 缓存DOM元素
        cacheElements();
        
        // 绑定事件
        bindEvents();
        
        // 检查AI服务状态
        checkAIStatus();
        
        console.log('OASYS AI助手已初始化');
    }

    /**
     * 创建AI助手DOM结构
     */
    function createAIAssistantDOM() {
        const container = document.createElement('div');
        container.id = 'ai-assistant-container';
        container.innerHTML = `
            <!-- AI助手悬浮按钮 -->
            <button class="ai-assistant-float-btn" id="ai-float-btn" title="AI助手">
                <i class="glyphicon glyphicon-comment"></i>
                <span class="ai-badge"></span>
            </button>
            
            <!-- AI助手聊天窗口 -->
            <div class="ai-assistant-chat" id="ai-chat-window">
                <!-- 头部 -->
                <div class="ai-chat-header">
                    <div class="ai-chat-header-left">
                        <div class="ai-chat-avatar">
                            <i class="glyphicon glyphicon-user"></i>
                        </div>
                        <div class="ai-chat-title">
                            <h4>智能助手</h4>
                            <span>随时为您解答问题</span>
                        </div>
                    </div>
                    <div class="ai-chat-header-actions">
                        <button id="ai-clear-btn" title="清除对话">
                            <i class="glyphicon glyphicon-trash"></i>
                        </button>
                        <button id="ai-close-btn" title="关闭">
                            <i class="glyphicon glyphicon-remove"></i>
                        </button>
                    </div>
                </div>
                
                <!-- 消息区域 -->
                <div class="ai-chat-messages" id="ai-messages">
                    <div class="ai-welcome-message">
                        <h5>👋 您好！我是OASYS智能助手</h5>
                        <p>我可以帮您：<br>
                        • 解答OA系统使用问题<br>
                        • 协助处理办公流程<br>
                        • 提供日程管理建议<br>
                        • 快速找到所需功能</p>
                        <div class="ai-quick-actions">
                            <button class="ai-quick-action-btn" data-question="如何发起请假申请？">请假申请</button>
                            <button class="ai-quick-action-btn" data-question="怎么查看我的考勤记录？">考勤查询</button>
                            <button class="ai-quick-action-btn" data-question="如何发送邮件？">发送邮件</button>
                            <button class="ai-quick-action-btn" data-question="系统有哪些功能模块？">功能介绍</button>
                        </div>
                    </div>
                </div>
                
                <!-- 输入区域 -->
                <div class="ai-chat-input-area">
                    <div class="ai-chat-input-wrapper">
                        <textarea class="ai-chat-input" id="ai-input" 
                            placeholder="请输入您的问题..." rows="1"
                            maxlength="2000"></textarea>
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

    /**
     * 缓存DOM元素
     */
    function cacheElements() {
        elements = {
            floatBtn: document.getElementById('ai-float-btn'),
            chatWindow: document.getElementById('ai-chat-window'),
            messages: document.getElementById('ai-messages'),
            input: document.getElementById('ai-input'),
            sendBtn: document.getElementById('ai-send-btn'),
            closeBtn: document.getElementById('ai-close-btn'),
            clearBtn: document.getElementById('ai-clear-btn')
        };
    }

    /**
     * 绑定事件
     */
    function bindEvents() {
        // 悬浮按钮点击
        elements.floatBtn.addEventListener('click', toggleChat);
        
        // 关闭按钮
        elements.closeBtn.addEventListener('click', closeChat);
        
        // 清除按钮
        elements.clearBtn.addEventListener('click', clearConversation);
        
        // 发送按钮
        elements.sendBtn.addEventListener('click', sendMessage);
        
        // 输入框事件
        elements.input.addEventListener('input', handleInput);
        elements.input.addEventListener('keydown', handleKeyDown);
        
        // 快捷问题按钮
        document.querySelectorAll('.ai-quick-action-btn').forEach(btn => {
            btn.addEventListener('click', function() {
                const question = this.getAttribute('data-question');
                elements.input.value = question;
                handleInput();
                sendMessage();
            });
        });
        
        // 点击外部关闭
        document.addEventListener('click', function(e) {
            if (aiState.isOpen && 
                !elements.chatWindow.contains(e.target) && 
                !elements.floatBtn.contains(e.target)) {
                closeChat();
            }
        });
    }

    /**
     * 切换聊天窗口显示
     */
    function toggleChat() {
        if (aiState.isOpen) {
            closeChat();
        } else {
            openChat();
        }
    }

    /**
     * 打开聊天窗口
     */
    function openChat() {
        elements.chatWindow.classList.add('active');
        aiState.isOpen = true;
        elements.input.focus();
        scrollToBottom();
    }

    /**
     * 关闭聊天窗口
     */
    function closeChat() {
        elements.chatWindow.classList.remove('active');
        aiState.isOpen = false;
    }

    /**
     * 处理输入
     */
    function handleInput() {
        const value = elements.input.value.trim();
        elements.sendBtn.disabled = value.length === 0 || aiState.isTyping;
        
        // 自动调整高度
        elements.input.style.height = 'auto';
        elements.input.style.height = Math.min(elements.input.scrollHeight, 100) + 'px';
    }

    /**
     * 处理键盘事件
     */
    function handleKeyDown(e) {
        if (e.key === 'Enter' && !e.shiftKey) {
            e.preventDefault();
            if (!elements.sendBtn.disabled) {
                sendMessage();
            }
        }
    }

    /**
     * 发送消息
     */
    function sendMessage() {
        const message = elements.input.value.trim();
        if (!message || aiState.isTyping) return;

        // 添加用户消息到界面
        addMessage('user', message);
        
        // 清空输入框
        elements.input.value = '';
        elements.input.style.height = 'auto';
        handleInput();
        
        // 显示输入中状态
        showTypingIndicator();
        
        // 发送到服务器
        sendToAI(message);
    }

    /**
     * 发送消息到AI
     */
    function sendToAI(message) {
        aiState.isTyping = true;
        elements.sendBtn.disabled = true;

        const requestData = {
            message: message,
            conversationId: aiState.conversationId
        };

        fetch(AI_CONFIG.apiEndpoint, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json'
            },
            body: JSON.stringify(requestData)
        })
        .then(response => response.json())
        .then(data => {
            hideTypingIndicator();
            aiState.isTyping = false;
            elements.sendBtn.disabled = false;
            
            if (data.success) {
                // 保存会话ID
                if (data.conversationId) {
                    aiState.conversationId = data.conversationId;
                }
                
                // 添加AI回复
                addMessage('assistant', data.content);
                
                // 重置重试计数
                aiState.retryCount = 0;
            } else {
                // 显示错误
                addMessage('assistant', '❌ ' + (data.message || '服务暂时不可用，请稍后重试'));
            }
        })
        .catch(error => {
            console.error('AI请求失败:', error);
            hideTypingIndicator();
            aiState.isTyping = false;
            elements.sendBtn.disabled = false;
            
            // 重试逻辑
            if (aiState.retryCount < AI_CONFIG.maxRetries) {
                aiState.retryCount++;
                addMessage('assistant', `⚠️ 请求失败，正在重试 (${aiState.retryCount}/${AI_CONFIG.maxRetries})...`);
                setTimeout(() => {
                    hideTypingIndicator();
                    sendToAI(message);
                }, AI_CONFIG.retryDelay * aiState.retryCount);
            } else {
                addMessage('assistant', '❌ 服务连接失败，请检查网络后重试。');
                aiState.retryCount = 0;
            }
        });
    }

    /**
     * 添加消息到界面
     */
    function addMessage(role, content) {
        const messageDiv = document.createElement('div');
        messageDiv.className = `ai-message ${role}`;
        
        const time = new Date().toLocaleTimeString('zh-CN', { 
            hour: '2-digit', 
            minute: '2-digit' 
        });
        
        const avatarIcon = role === 'user' ? 'glyphicon-user' : 'glyphicon-robot';
        const avatarText = role === 'user' ? '我' : 'AI';
        
        // 处理内容中的换行和代码
        const formattedContent = formatMessage(content);
        
        messageDiv.innerHTML = `
            <div class="ai-message-avatar" title="${avatarText}">
                <i class="glyphicon ${avatarIcon}"></i>
            </div>
            <div class="ai-message-wrapper">
                <div class="ai-message-content">${formattedContent}</div>
                <div class="ai-message-time">${time}</div>
            </div>
        `;
        
        elements.messages.appendChild(messageDiv);
        scrollToBottom();
        
        // 保存到历史
        aiState.messageHistory.push({ role, content, time });
    }

    /**
     * 格式化消息内容
     */
    function formatMessage(content) {
        if (!content) return '';
        
        // 转义HTML
        let formatted = content
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;');
        
        // 处理代码块
        formatted = formatted.replace(/```([\s\S]*?)```/g, function(match, code) {
            return `<pre><code>${code}</code></pre>`;
        });
        
        // 处理行内代码
        formatted = formatted.replace(/`([^`]+)`/g, '<code>$1</code>');
        
        // 处理换行
        formatted = formatted.replace(/\n/g, '<br>');
        
        // 处理链接
        formatted = formatted.replace(
            /(https?:\/\/[^\s<]+)/g, 
            '<a href="$1" target="_blank" style="color: #667eea;">$1</a>'
        );
        
        return formatted;
    }

    /**
     * 显示输入中指示器
     */
    function showTypingIndicator() {
        // 移除已有的指示器
        hideTypingIndicator();
        
        const indicator = document.createElement('div');
        indicator.id = 'ai-typing-indicator';
        indicator.className = 'ai-typing-indicator active';
        indicator.innerHTML = '<span></span><span></span><span></span>';
        
        elements.messages.appendChild(indicator);
        scrollToBottom();
    }

    /**
     * 隐藏输入中指示器
     */
    function hideTypingIndicator() {
        const indicator = document.getElementById('ai-typing-indicator');
        if (indicator) {
            indicator.remove();
        }
    }

    /**
     * 滚动到底部
     */
    function scrollToBottom() {
        elements.messages.scrollTop = elements.messages.scrollHeight;
    }

    /**
     * 清除会话
     */
    function clearConversation() {
        if (!confirm('确定要清除当前对话吗？')) {
            return;
        }

        // 清空消息区域，只保留欢迎消息
        elements.messages.innerHTML = `
            <div class="ai-welcome-message">
                <h5>👋 对话已清除</h5>
                <p>有什么可以帮助您的吗？</p>
                <div class="ai-quick-actions">
                    <button class="ai-quick-action-btn" data-question="如何发起请假申请？">请假申请</button>
                    <button class="ai-quick-action-btn" data-question="怎么查看我的考勤记录？">考勤查询</button>
                    <button class="ai-quick-action-btn" data-question="如何发送邮件？">发送邮件</button>
                    <button class="ai-quick-action-btn" data-question="系统有哪些功能模块？">功能介绍</button>
                </div>
            </div>
        `;
        
        // 重新绑定快捷按钮事件
        elements.messages.querySelectorAll('.ai-quick-action-btn').forEach(btn => {
            btn.addEventListener('click', function() {
                const question = this.getAttribute('data-question');
                elements.input.value = question;
                handleInput();
                sendMessage();
            });
        });
        
        // 重置状态
        aiState.conversationId = null;
        aiState.messageHistory = [];
        aiState.retryCount = 0;

        // 发送清除请求到服务器
        fetch(AI_CONFIG.clearEndpoint, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded'
            },
            body: 'conversationId=' + (aiState.conversationId || '')
        }).catch(error => {
            console.error('清除会话失败:', error);
        });
    }

    /**
     * 检查AI服务状态
     */
    function checkAIStatus() {
        fetch(AI_CONFIG.statusEndpoint)
            .then(response => response.json())
            .then(data => {
                if (!data.success) {
                    console.warn('AI服务未配置');
                }
            })
            .catch(error => {
                console.error('检查AI状态失败:', error);
            });
    }

    // 页面加载完成后初始化
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }

    // 暴露全局接口
    window.OASYS_AI = {
        open: openChat,
        close: closeChat,
        toggle: toggleChat,
        send: function(message) {
            openChat();
            elements.input.value = message;
            handleInput();
            sendMessage();
        }
    };

})();