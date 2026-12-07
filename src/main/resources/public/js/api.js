/* Make 'N' Break — talking to the Java server: JSON requests and the live room stream */
(function (root) {
  'use strict';

  /** Error from the server: .code is a translation key such as "roomFull". */
  class ApiError extends Error {
    constructor(status, code) { super(code); this.status = status; this.code = code; }
  }

  async function request(method, url, body) {
    const opts = { method, headers: { Accept: 'application/json' }, credentials: 'same-origin' };
    if (method !== 'GET') {
      opts.headers['Content-Type'] = 'application/json';
      opts.body = JSON.stringify(body || {});
    }
    let res;
    try { res = await fetch(url, opts); } catch (e) { throw new ApiError(0, 'offline'); }
    let data = null;
    try { data = await res.json(); } catch (e) { data = null; }
    if (!res.ok) throw new ApiError(res.status, (data && data.error) || 'serverError');
    return data;
  }

  const get = url => request('GET', url);
  const post = (url, body) => request('POST', url, body);

  /**
   * Opens the live stream of a room. The browser reconnects by itself after a network hiccup.
   * handlers: { state(data), notice(data), open(), lost() }
   */
  function stream(code, handlers) {
    const es = new EventSource('/api/rooms/' + encodeURIComponent(code) + '/events');
    let lostTimer = null;
    es.addEventListener('open', () => { clearTimeout(lostTimer); handlers.open && handlers.open(); });
    es.addEventListener('state', e => { try { handlers.state(JSON.parse(e.data)); } catch (err) { console.error(err); } });
    es.addEventListener('notice', e => { try { handlers.notice && handlers.notice(JSON.parse(e.data)); } catch (err) { console.error(err); } });
    es.addEventListener('error', () => {
      clearTimeout(lostTimer);
      lostTimer = setTimeout(() => handlers.lost && handlers.lost(es.readyState), 1500);
    });
    return { close() { clearTimeout(lostTimer); es.close(); }, get readyState() { return es.readyState; } };
  }

  root.MNB = Object.assign(root.MNB || {}, { api: { get, post, stream, ApiError } });
})(window);
