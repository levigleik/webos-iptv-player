// Exposes the HLS and MPEG-TS MSE engines to the app through globals.
import Hls from 'hls.js';
import mpegts from 'mpegts.js';

(window as unknown as Record<string, unknown>).__Hls = Hls;
(window as unknown as Record<string, unknown>).__mpegts = mpegts;
