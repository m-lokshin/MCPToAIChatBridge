package mcptoai.chrome;

import mcptoai.config.AppConfig;

/**
 * Reads AI-chat page text and types replies into the chat input via CDP-evaluated JavaScript.
 */
public final class ChatPage {

    private final ChromeCdpClient cdp;
    private final AppConfig.ChatConfig chat;

    public ChatPage(ChromeCdpClient cdp, AppConfig.ChatConfig chat) {
        this.cdp = cdp;
        this.chat = chat;
    }

    public String readVisibleText() throws Exception {
        String selector = escapeJs(chat.pageTextSelector);
        String js = """
                (() => {
                  const root = document.querySelector(%s) || document.body;
                  return root ? (root.innerText || '') : '';
                })()
                """.formatted(selector);
        return cdp.evaluateString(js);
    }

    public boolean sendMessage(String text) throws Exception {
        String selector = escapeJs(chat.inputSelector);
        String payload = escapeJs(text);
        boolean submit = chat.submitWithEnter;
        // Async: fill composer, wait briefly for React to enable Send, then click it.
        String js = """
                (async () => {
                  const selectors = %s.split(',').map(s => s.trim()).filter(Boolean);
                  let el = null;
                  for (const sel of selectors) {
                    el = document.querySelector(sel);
                    if (el) break;
                  }
                  if (!el) return 'NO_INPUT';

                  const text = %s;
                  el.focus();

                  if (el.isContentEditable || el.getAttribute('contenteditable') === 'true') {
                    // Prefer insertText so ProseMirror/React update composer state (enables Send).
                    const sel = window.getSelection();
                    const range = document.createRange();
                    range.selectNodeContents(el);
                    sel.removeAllRanges();
                    sel.addRange(range);
                    const inserted = document.execCommand('insertText', false, text);
                    if (!inserted) {
                      el.textContent = '';
                      el.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'deleteContent' }));
                      el.textContent = text;
                      el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text, inputType: 'insertText' }));
                    }
                  } else {
                    const proto = Object.getPrototypeOf(el);
                    const desc = Object.getOwnPropertyDescriptor(proto, 'value')
                      || Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value')
                      || Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value');
                    if (desc && desc.set) {
                      desc.set.call(el, text);
                    } else {
                      el.value = text;
                    }
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                  }

                  if (!(%s)) return 'OK';

                  const findSendButton = () => {
                    const candidates = [
                      'button[data-testid="send-button"]',
                      'button[data-testid="composer-send-button"]',
                      '#composer-submit-button',
                      'button[aria-label="Send message"]',
                      'button[aria-label*="Send message"]',
                      'button[aria-label*="Send"]',
                      'button[aria-label*="Отправить"]',
                    ];
                    for (const sel of candidates) {
                      const btn = document.querySelector(sel);
                      if (btn) return btn;
                    }
                    const form = el.closest('form');
                    if (form) {
                      const submitBtn = form.querySelector('button[type="submit"]');
                      if (submitBtn) return submitBtn;
                    }
                    // Composer: last non-disabled button near the input.
                    const root = el.closest('form') || el.parentElement || document;
                    const buttons = Array.from(root.querySelectorAll('button')).reverse();
                    return buttons.find(b => !b.disabled && b.offsetParent !== null) || null;
                  };

                  const clickSend = () => {
                    const btn = findSendButton();
                    if (!btn || btn.disabled) return false;
                    btn.click();
                    return true;
                  };

                  // Wait until Send becomes enabled (React/ProseMirror needs a tick after insert).
                  for (let i = 0; i < 20; i++) {
                    if (clickSend()) return 'OK';
                    await new Promise(r => setTimeout(r, 50));
                  }

                  // Fallback: Enter key on the composer.
                  const opts = { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true };
                  el.dispatchEvent(new KeyboardEvent('keydown', opts));
                  el.dispatchEvent(new KeyboardEvent('keypress', opts));
                  el.dispatchEvent(new KeyboardEvent('keyup', opts));
                  return clickSend() ? 'OK' : 'NO_SEND';
                })()
                """.formatted(selector, payload, submit);
        String result = cdp.evaluateString(js);
        return "OK".equals(result);
    }

    private static String escapeJs(String value) {
        if (value == null) {
            return "''";
        }
        return "'" + value
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029")
                + "'";
    }
}
