(() => {
  function fitCanvas() {
    const scale = Math.min(window.innerWidth / 1920, window.innerHeight / 1080);
    document.documentElement.style.setProperty('--desktop-scale', String(scale));
  }

  fitCanvas();
  window.addEventListener('resize', fitCanvas);
})();
