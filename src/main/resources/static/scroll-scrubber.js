// to format videos, use
// ffmpeg -i input.mp4 -vf "fps=80" frame_%04d.png
// in the target folder

class ScrollScrubber {
  constructor(containerElement) {
    this.container = containerElement;
    this.canvas = this.container.querySelector("canvas");
    if (!this.canvas) return;

    this.context = this.canvas.getContext("2d");

    this.frameCount = parseInt(this.container.dataset.frames) || 80;
    this.folderName = this.container.dataset.folder || "test_video";

    this.images = [];
    this.currentIndex = 1;

    this.init();
  }

  currentFrame(index) {
    return `/videos/${this.folderName}/frame_${index.toString().padStart(4, "0")}.png`;
  }

  init() {
    this.resizeCanvas();
    this.loadImages();
    this.bindEvents();
  }

  resizeCanvas() {
    this.canvas.width = window.innerWidth;
    this.canvas.height = window.innerHeight;
  }

  loadImages() {
    for (let i = 1; i <= this.frameCount; i++) {
      const img = new Image();
      img.onload = () => {
        // redraw whenever the frame we currently need finishes loading
        if (i === this.currentIndex) this.renderFrame(this.currentIndex);
      };
      img.onerror = () => console.error("scrubber: failed to load", img.src);
      img.src = this.currentFrame(i);
      this.images.push(img);
    }
  }

  renderFrame(index) {
    const safeIndex = Math.min(this.frameCount, Math.max(1, index));
    this.currentIndex = safeIndex;
    const img = this.images[safeIndex - 1];
    if (!img || !img.complete || !img.naturalWidth) return;

    const imgRatio = img.naturalWidth / img.naturalHeight;
    const canvasRatio = this.canvas.width / this.canvas.height;
    let drawWidth, drawHeight, drawX, drawY;

    if (canvasRatio > imgRatio) {
      drawWidth = this.canvas.width;
      drawHeight = this.canvas.width / imgRatio;
      drawX = 0;
      drawY = (this.canvas.height - drawHeight) / 2;
    } else {
      drawWidth = this.canvas.height * imgRatio;
      drawHeight = this.canvas.height;
      drawX = (this.canvas.width - drawWidth) / 2;
      drawY = 0;
    }

    this.context.drawImage(img, drawX, drawY, drawWidth, drawHeight);
  }

  bindEvents() {
    window.addEventListener("scroll", () => this.onScroll());
    window.addEventListener("resize", () => {
      this.resizeCanvas();
      this.onScroll();
    });
  }

  onScroll() {
    const rect = this.container.getBoundingClientRect();

    if (rect.top <= window.innerHeight && rect.bottom >= 0) {
      const totalStickyDistance = rect.height - window.innerHeight;
      const scrolledInsideContainer = -rect.top;
      const scrollFraction = Math.max(
        0,
        Math.min(1, scrolledInsideContainer / totalStickyDistance),
      );

      let frameIndex = Math.floor(scrollFraction * this.frameCount) + 1;
      if (frameIndex < 1) frameIndex = 1;
      if (frameIndex > this.frameCount) frameIndex = this.frameCount;

      requestAnimationFrame(() => this.renderFrame(frameIndex));
    }
  }
}

document.querySelectorAll(".scroll-container").forEach((container) => {
  new ScrollScrubber(container);
});
