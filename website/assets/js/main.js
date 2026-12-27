/* 不挂科课表 官网 · 动画与交互（anime.js v4.5）
   设计依据：docs/design/website/design.md §4
   规则：只动 transform/opacity；reduced-motion 或 anime 缺失时整体降级为静态可读。
   注意：v4.5 的时间轴 API 是 anime.createTimeline()（v3 的 anime.timeline 已不存在）；
   任何一步异常都必须降级为「全部内容立即可见」，绝不能把页面卡在 opacity:0。 */
(function () {
  'use strict';
  window.__siteReady = true;

  var root = document.documentElement;
  var reduceMotion = !!(window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches);
  var animOn = root.classList.contains('js-anim') && typeof window.anime !== 'undefined' && !reduceMotion;

  // anime 加载失败或用户偏好减少动效：撤掉隐藏态，保证页面完整可读
  if (!animOn) root.classList.remove('js-anim');

  function clearTransform(el) { if (el) el.style.transform = ''; }
  function lightHighlights(scope) {
    if (!scope) return;
    var nodes = [];
    if (scope.nodeType === 1 && scope.classList &&
        (scope.classList.contains('hl-pen') || scope.classList.contains('mark'))) {
      nodes.push(scope);
    }
    if (scope.querySelectorAll) {
      nodes = nodes.concat(Array.prototype.slice.call(scope.querySelectorAll('.hl-pen, .mark')));
    }
    nodes.forEach(function (n) { n.classList.add('is-lit'); });
  }
  function reveal(el) {
    if (el) {
      el.style.opacity = '1';
      clearTransform(el);
      if (el.classList && el.classList.contains('line-mask') && el.querySelector) {
        var inner = el.querySelector('.line-inner');
        if (inner) { inner.style.opacity = '1'; clearTransform(inner); }
      }
      if (el.querySelectorAll) {
        Array.prototype.forEach.call(el.querySelectorAll('.line-inner'), function (n) {
          n.style.opacity = '1';
          clearTransform(n);
        });
      }
      lightHighlights(el);
    }
  }
  function later(fn, ms) { setTimeout(fn, ms); }

  // 终极降级：取消在跑的动画，把所有 .anim 强制显示，页面永远可读
  function failSafe(where, err) {
    animOn = false;
    root.classList.remove('js-anim');
    var els = document.querySelectorAll('.anim');
    try { if (window.anime && anime.remove) anime.remove(els); } catch (ignored) { }
    Array.prototype.forEach.call(els, reveal);
    lightHighlights(document);
    if (window.console && console.warn) console.warn('[site] anim fallback @' + where + ':', err);
  }
  function attempt(where, fn) {
    if (!animOn) return;
    try { fn(); } catch (e) { failSafe(where, e); }
  }

  /* ---------- 移动端菜单 ---------- */
  function initMenu() {
    var burger = document.getElementById('navBurger');
    var links = document.getElementById('navLinks');
    if (!burger || !links) return;

    function setMenu(open) {
      links.classList.toggle('open', open);
      burger.setAttribute('aria-expanded', open ? 'true' : 'false');
      burger.setAttribute('aria-label', open ? '关闭菜单' : '打开菜单');
    }
    burger.addEventListener('click', function () {
      setMenu(!links.classList.contains('open'));
    });
    links.addEventListener('click', function (e) {
      if (e.target && e.target.tagName === 'A') setMenu(false);
    });
    document.addEventListener('keydown', function (e) {
      if ((e.key === 'Escape' || e.key === 'Esc') && links.classList.contains('open')) {
        setMenu(false);
        burger.focus();
      }
    });
    document.addEventListener('click', function (e) {
      if (!links.classList.contains('open')) return;
      if (!links.contains(e.target) && !burger.contains(e.target)) setMenu(false);
    });
  }

  /* ---------- 顶部进度条 / 导航状态 / 返回顶部 ---------- */
  function initChrome() {
    var nav = document.querySelector('.nav');
    var progress = document.querySelector('.scroll-progress');
    if (!progress) {
      progress = document.createElement('div');
      progress.className = 'scroll-progress';
      progress.setAttribute('aria-hidden', 'true');
      document.body.appendChild(progress);
    }

    var toTop = document.createElement('button');
    toTop.type = 'button';
    toTop.className = 'to-top';
    toTop.setAttribute('aria-label', '返回顶部');
    toTop.setAttribute('aria-hidden', 'true');
    toTop.tabIndex = -1;
    toTop.textContent = '↑';
    document.body.appendChild(toTop);

    var navAnchors = Array.prototype.slice.call(document.querySelectorAll('.nav-links a'));
    var page = (location.pathname.split('/').pop() || 'index.html').toLowerCase();
    var sectionLinks = [];

    navAnchors.forEach(function (a) {
      var href = a.getAttribute('href') || '';
      var base = href.split('#')[0].toLowerCase();
      if (href.charAt(0) !== '#') {
        if (base === page) {
          a.classList.add('is-active');
          a.setAttribute('aria-current', 'page');
        }
      } else {
        var target = null;
        try { target = document.querySelector(href); } catch (ignored) { }
        if (target) sectionLinks.push({ link: a, target: target });
      }
    });

    function currentY() {
      return window.pageYOffset || document.documentElement.scrollTop || document.body.scrollTop || 0;
    }

    function updateActiveSection(y) {
      if (!sectionLinks.length) return;
      var line = y + Math.min(window.innerHeight * 0.36, 280);
      var current = null;
      sectionLinks.forEach(function (item) {
        var rect = item.target.getBoundingClientRect();
        var top = rect.top + y;
        item.link.classList.remove('is-active');
        item.link.removeAttribute('aria-current');
        if (top <= line) current = item;
      });
      if (current) {
        current.link.classList.add('is-active');
        current.link.setAttribute('aria-current', 'location');
      }
    }

    var ticking = false;
    function update() {
      ticking = false;
      var y = currentY();
      var doc = document.documentElement;
      var max = Math.max(1, doc.scrollHeight - window.innerHeight);
      var ratio = Math.max(0, Math.min(1, y / max));
      progress.style.transform = 'scaleX(' + ratio.toFixed(4) + ')';
      if (nav) nav.classList.toggle('is-scrolled', y > 8);
      updateActiveSection(y);
      var showTop = y > Math.max(420, window.innerHeight * 0.75);
      toTop.classList.toggle('show', showTop);
      toTop.tabIndex = showTop ? 0 : -1;
      toTop.setAttribute('aria-hidden', showTop ? 'false' : 'true');
    }
    function onScroll() {
      if (ticking) return;
      ticking = true;
      var raf = window.requestAnimationFrame || function (f) { return setTimeout(f, 16); };
      raf(update);
    }

    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('resize', onScroll, { passive: true });
    update();

    toTop.addEventListener('click', function () {
      try {
        window.scrollTo({ top: 0, behavior: reduceMotion ? 'auto' : 'smooth' });
      } catch (e) {
        window.scrollTo(0, 0);
      }
    });
  }

  /* ---------- Hero 开屏入场（分组 setTimeout + anime.animate） ----------
     不用 v4 的 Timeline API：4.5 上 createTimeline 的子动画不自动播放（实测静默两秒），
     已两次踩坑；anime.animate 是滚动揭示/数字动画验证过的可靠原语，用它手工编排顺序：
     徽章(0) → 标题遮罩(220) + 逐行抽起(300) → 描述/按钮/徽章片(580) → 手机(620)
     → 小组件(1040) → 开门卡(1180)；标题荧光笔在行抽起后擦入。 */
  function heroEntrance() {
    var badge = document.getElementById('heroBadge');
    var phone = document.getElementById('heroPhone');
    var widget = document.getElementById('heroWidget');
    var door = document.getElementById('heroDoor');
    var titleLines = document.querySelectorAll('.hero-title .anim');
    var titleInners = document.querySelectorAll('.hero-title .line-inner');
    var rest = document.querySelectorAll('.hero-desc, .hero-cta, .hero-chips');
    var counter = document.querySelector('[data-count]');
    if (!badge && !phone && !titleLines.length && !rest.length && !counter) return;

    // 编排原语：delay 毫秒后启动一组动画，动画结束（最迟 duration + 350ms）强制显示
    function stage(delay, targets, params) {
      var list = [];
      if (targets) {
        if (typeof targets === 'string') list = [targets];
        else if (targets.nodeType === 1) list = [targets];
        else if (targets.length !== undefined) list = Array.prototype.slice.call(targets);
      }
      list = list.filter(Boolean);
      if (!list.length) return;
      later(function () {
        try {
          anime.animate(Object.assign({ targets: list }, params));
        } catch (e) {
          list.forEach(reveal);
          return;
        }
        later(function () { list.forEach(reveal); }, (params.duration || 550) + 350);
      }, delay);
    }

    stage(0, badge, {
      opacity: [0, 1], translateY: [18, 0], rotate: ['-8deg', '-1.5deg'], scale: [0.86, 1],
      duration: 680, ease: 'out(4)'
    });
    stage(220, titleLines, {
      opacity: [0, 1], translateY: [16, 0], duration: 520,
      delay: anime.stagger(85), ease: 'out(3)'
    });
    stage(300, titleInners, {
      translateY: ['112%', '0%'], duration: 920,
      delay: anime.stagger(105), ease: 'out(4)'
    });
    stage(580, rest, {
      opacity: [0, 1], translateY: [18, 0], duration: 540,
      delay: anime.stagger(80), ease: 'out(3)'
    });
    stage(620, phone, {
      opacity: [0, 1], translateY: [58, 0], rotate: ['7deg', '2deg'], scale: [0.86, 1],
      duration: 1000, ease: 'out(4)'
    });
    stage(1040, widget, {
      opacity: [0, 1], translateY: [-26, 0], rotate: ['-9deg', '-3deg'], scale: [0.8, 1],
      duration: 720, ease: 'out(4)'
    });
    stage(1180, door, {
      opacity: [0, 1], translateX: [-30, 0], rotate: ['-9deg', '-2.5deg'], scale: [0.82, 1],
      duration: 720, ease: 'out(4)'
    });

    // 标题荧光笔擦入（等第二行抽起后）
    var heroTitle = document.querySelector('.hero-title');
    later(function () { lightHighlights(heroTitle); }, 700);

    // 全场兜底：约 2.6s 后无论哪一环出问题都强制显示
    var heroEls = [badge, phone, widget, door].concat(
      Array.prototype.slice.call(titleLines),
      Array.prototype.slice.call(titleInners),
      Array.prototype.slice.call(rest)
    ).filter(Boolean);
    later(function () { heroEls.forEach(reveal); }, 2700);

    // 数字 count-up：200+（跟在描述文字之后，550ms 起跳）
    if (counter) {
      var target = parseInt(counter.getAttribute('data-count'), 10) || 0;
      var obj = { v: 0 };
      later(function () {
        counter.textContent = '0+';
        try {
          anime.animate(obj, {
            v: target, duration: 1400, ease: 'out(3)',
            onUpdate: function () { counter.textContent = Math.round(obj.v) + '+'; },
            onComplete: function () { counter.textContent = target + '+'; }
          });
        } catch (e) { counter.textContent = target + '+'; }
        later(function () { counter.textContent = target + '+'; }, 1700);
      }, 550);
      counter.textContent = '0+';
    }
  }

  /* ---------- 指针视差 / 卡片 3D 倾斜（仅桌面精细指针） ---------- */
  function initPointer() {
    if (reduceMotion) return;
    if (!window.matchMedia || !window.matchMedia('(hover: hover) and (pointer: fine)').matches) return;

    var art = document.querySelector('.hero-art');
    if (art) {
      var artMove = function (e) {
        var r = art.getBoundingClientRect();
        if (!r.width || !r.height) return;
        var nx = ((e.clientX - r.left) / r.width - 0.5) * 2;
        var ny = ((e.clientY - r.top) / r.height - 0.5) * 2;
        art.style.setProperty('--tx', (nx * 10).toFixed(2) + 'px');
        art.style.setProperty('--ty', (ny * 8).toFixed(2) + 'px');
      };
      var artLeave = function () {
        art.style.setProperty('--tx', '0px');
        art.style.setProperty('--ty', '0px');
      };
      art.addEventListener('pointermove', artMove);
      art.addEventListener('pointerleave', artLeave);
    }

    var cards = document.querySelectorAll('.hl-card');
    Array.prototype.forEach.call(cards, function (card) {
      var move = function (e) {
        var r = card.getBoundingClientRect();
        if (!r.width || !r.height) return;
        var nx = ((e.clientX - r.left) / r.width - 0.5) * 2;
        var ny = ((e.clientY - r.top) / r.height - 0.5) * 2;
        card.style.setProperty('--ry', (nx * 3.2).toFixed(2) + 'deg');
        card.style.setProperty('--rx', (-ny * 3.2).toFixed(2) + 'deg');
      };
      var leave = function () {
        card.style.setProperty('--rx', '0deg');
        card.style.setProperty('--ry', '0deg');
      };
      card.addEventListener('pointermove', move);
      card.addEventListener('pointerleave', leave);
    });
  }

  /* ---------- 滚动揭示（scroll 事件轮询，不依赖 IntersectionObserver） ----------
     实测该环境下 IO 不可靠：首次相交通知被吞、滚动中还有漏触发，导致元素「直接冒出/一直隐身」。
     改为 scroll/resize + 定时补扫：元素顶边进入视口 90% 线即播入场动画（自上而下依次触发），
     每个元素只触发一次；动画失败或超时兜底强制显示。 */
  function scrollReveal() {
    var hero = document.querySelector('.hero');
    var pending = Array.prototype.filter.call(document.querySelectorAll('.anim'), function (el) {
      return !(hero && hero.contains(el));
    }).filter(function (el) {
      return !el.hasAttribute('data-revealed') && el.style.opacity !== '1';
    });
    if (!pending.length) return;

    function playEl(el, delay) {
      if (!el || el.getAttribute('data-revealed')) return;
      el.setAttribute('data-revealed', '1');      // 立即占位，防同帧重复触发
      later(function () {
        var params = { opacity: [0, 1], duration: 600, ease: 'out(3)' };
        var mode = el.getAttribute('data-reveal') || 'up';
        if (mode === 'fade') {
          params.translateY = [10, 0];
        } else if (mode === 'left') {
          params.translateX = [-26, 0];
          params.rotate = ['-1.2deg', '0deg'];
        } else if (mode === 'right') {
          params.translateX = [26, 0];
          params.rotate = ['1.2deg', '0deg'];
        } else {
          params.translateY = [24, 0];
          params.rotate = ['-1.2deg', '0deg'];
        }
        try {
          anime.animate(el, params);
        } catch (e) { /* 播不了也无所谓，下面兜底会显示 */ }
        later(function () { lightHighlights(el); }, 140);
        later(function () { reveal(el); }, 820);
      }, delay || 0);
    }

    function sweep() {
      if (!animOn) return;
      var vh = innerHeight;
      var rest = [];
      var batch = [];
      for (var i = 0; i < pending.length; i++) {
        var el = pending[i];
        if (el.getAttribute('data-revealed')) continue;
        var r = el.getBoundingClientRect();
        if (r.top < vh && r.bottom > 0) {
          batch.push(el);                      // 进入视口任意部分 → 入场动画
        } else if (r.bottom <= 0) {
          playEl(el, 0);                       // 被快速跳过也播（离屏进行，回滚可见尾段）
        } else {
          rest.push(el);                       // 视口外 → 继续等
        }
      }
      // 同一批按 DOM 顺序 70ms 级联，形成自上而下的依次入场
      batch.forEach(function (el, idx) { playEl(el, idx * 70); });
      pending = rest;
      if (!pending.length) {
        window.removeEventListener('scroll', onScroll);
        window.removeEventListener('resize', onScroll);
      }
    }

    var ticking = false;
    function onScroll() {
      if (ticking) return;
      ticking = true;
      (window.requestAnimationFrame || function (f) { setTimeout(f, 16); })(function () {
        ticking = false;
        sweep();
      });
    }
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('resize', onScroll, { passive: true });

    sweep();            // 首屏立即扫
    later(sweep, 600);  // 定时补扫（防滚动事件缺失/被节流）
    later(sweep, 1500);
    later(sweep, 3000);
    // 终极兜底：4s 后视口内/刚被跳过的还没入场 → 也走带动画的入场
    later(function () {
      pending.slice().forEach(function (el) {
        var r = el.getBoundingClientRect();
        if ((r.top < innerHeight && r.bottom > 0) || r.bottom <= 0) {
          playEl(el, 0);
        }
      });
    }, 4000);
  }

  /* ---------- 更新日志时间线（changelog.html） ---------- */
  function escapeHtml(s) {
    return String(s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function renderChangelog() {
    var host = document.getElementById('timeline');
    if (!host) return;

    fetch('data/changelog.json')
      .then(function (r) { if (!r.ok) throw new Error('http ' + r.status); return r.json(); })
      .then(function (data) {
        var versions = (data && data.versions) || [];
        if (!versions.length) throw new Error('empty');

        host.innerHTML = versions.map(function (v) {
          var src = v.source === 'release'
            ? '<span class="tl-src">Releases</span>'
            : '<span class="tl-src">应用内记录</span>';
          var date = v.date ? '<span class="tl-date">' + escapeHtml(v.date) + '</span>' : '';
          var link = v.url
            ? '<a class="tl-link" href="' + escapeHtml(v.url) + '">本版本 ↗</a>'
            : '<a class="tl-link" href="https://github.com/salt-fishes/buguake-timetable/releases">Releases ↗</a>';
          var items = (v.items || []).map(function (t) {
            return '<li>' + escapeHtml(t) + '</li>';
          }).join('');
          return '<div class="tl-item' + (animOn ? ' anim' : '') + '">' +
            '<span class="tl-ver">v' + escapeHtml(v.version) + '</span>' +
            date + src +
            '<ul>' + items + '</ul>' + link +
            '</div>';
        }).join('');

        host.classList.add('drawn');

        var els = host.querySelectorAll('.tl-item');
        if (animOn) {
          try {
            anime.animate(els, {
              opacity: [0, 1], translateY: [18, 0],
              delay: anime.stagger(65), duration: 520, ease: 'out(3)'
            });
          } catch (e) { failSafe('changelog', e); }
          // 兜底：无论如何按时显示
          later(function () {
            Array.prototype.forEach.call(els, reveal);
          }, 65 * els.length + 700);
        } else {
          Array.prototype.forEach.call(els, reveal);
        }
      })
      .catch(function () {
        host.innerHTML = '<p class="tl-loading">更新记录加载失败——请直接访问 ' +
          '<a href="https://github.com/salt-fishes/buguake-timetable/releases" ' +
          'style="color:var(--brand);font-weight:800">GitHub Releases</a> 查看。</p>';
      });
  }

  /* ---------- 启动（每步独立保护，任何失败都降级为全部可见） ---------- */
  try { initMenu(); } catch (e) { if (window.console && console.warn) console.warn('[site] menu:', e); }
  try { initChrome(); } catch (e) { failSafe('chrome', e); }
  try { initPointer(); } catch (e) { if (window.console && console.warn) console.warn('[site] pointer:', e); }
  attempt('hero', heroEntrance);
  attempt('reveal', scrollReveal);
  try { renderChangelog(); } catch (e) { failSafe('changelog', e); }
})();
