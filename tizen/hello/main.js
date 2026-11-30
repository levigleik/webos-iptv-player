/// <reference path="../../index.d.ts" />

// Phase-0 spike app (TZ-001, TZ-002, TZ-004): shows device facts and logs
// every remote key. Never logs the DUID.
(function () {
  'use strict';

  var factsEl = document.getElementById('facts');
  var keysEl = document.getElementById('keys');
  var lastBack = 0;

  function fact(label, value) {
    var dt = document.createElement('dt');
    var dd = document.createElement('dd');
    dt.textContent = label;
    dd.textContent = String(value);
    factsEl.appendChild(dt);
    factsEl.appendChild(dd);
  }

  function safe(fn) {
    try { return fn(); } catch (e) { return 'n/a (' + (e && e.message) + ')'; }
  }

  fact('User agent', navigator.userAgent);
  fact('Viewport', window.innerWidth + ' x ' + window.innerHeight);
  fact('Tizen platform', safe(function () {
    return tizen.systeminfo.getCapability('http://tizen.org/feature/platform.version');
  }));
  fact('Model', safe(function () { return webapis.productinfo.getRealModel(); }));
  fact('Firmware', safe(function () { return webapis.productinfo.getFirmware(); }));
  fact('MSE', typeof MediaSource !== 'undefined');
  fact('AVPlay', safe(function () { return typeof webapis.avplay; }));

  var supported = safe(function () {
    return tizen.tvinputdevice.getSupportedKeys().map(function (k) {
      return k.name + '=' + k.code;
    });
  });
  fact('Supported keys', Array.isArray(supported) ? supported.join(', ') : supported);

  var wanted = [
    'ColorF0Red', 'ColorF1Green', 'ColorF2Yellow', 'ColorF3Blue',
    'MediaPlay', 'MediaPause', 'MediaPlayPause', 'MediaStop',
    'MediaRewind', 'MediaFastForward', 'ChannelUp', 'ChannelDown',
    '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'Info'
  ];
  var registered = [];
  var failed = [];
  wanted.forEach(function (name) {
    try {
      tizen.tvinputdevice.registerKey(name);
      registered.push(name);
    } catch (e) {
      failed.push(name);
    }
  });
  fact('Registered', registered.join(', ') || 'none');
  fact('Failed to register', failed.join(', ') || 'none');

  document.addEventListener('keydown', function (e) {
    var li = document.createElement('li');
    li.textContent = 'keyCode=' + e.keyCode + ' key=' + e.key + ' code=' + e.code;
    keysEl.insertBefore(li, keysEl.firstChild);

    if (e.keyCode === 10009) {
      var now = Date.now();
      if (now - lastBack < 2000) {
        safe(function () { tizen.application.getCurrentApplication().exit(); });
      }
      lastBack = now;
    }
  });

  document.addEventListener('visibilitychange', function () {
    var li = document.createElement('li');
    li.textContent = 'visibilitychange hidden=' + document.hidden;
    keysEl.insertBefore(li, keysEl.firstChild);
  });
})();
