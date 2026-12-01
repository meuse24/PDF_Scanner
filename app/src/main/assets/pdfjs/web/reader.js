function resizeReaderViewport() {
  const height = window.innerHeight;
  if (height > 0) {
    document.documentElement.style.setProperty("--reader-viewport-height", height + "px");
  }
}

resizeReaderViewport();
window.addEventListener("resize", resizeReaderViewport);
window.visualViewport?.addEventListener("resize", resizeReaderViewport);

document.addEventListener("webviewerloaded", () => {
  const app = window.PDFViewerApplication;
  window.PDFViewerApplicationOptions.setAll({
    disablePreferences: true,
    enableScripting: false,
    enablePermissions: true,
    annotationEditorMode: -1,
    annotationMode: 1,
    externalLinkTarget: 1,
    enableSplitMerge: false,
    enableMerge: false,
    sidebarViewOnLoad: 0
  });
  app.initializedPromise.then(() => {
    app.eventBus.on("documenterror", () => { location.href = "reader-action:error"; });
    app.eventBus.on("documentinit", () => {
      resizeReaderViewport();
      initializeMainView(app);
    });
  });
});

function initializeMainView(app) {
  const viewer = app.pdfViewer;
  const container = viewer.container;
  const source = app.pdfDocument;
  let observer;
  let frame = 0;

  // WebView can finish loading the PDF before the native view has its final size.
  const layout = () => {
    cancelAnimationFrame(frame);
    frame = requestAnimationFrame(() => {
      if (app.pdfDocument !== source) {
        observer.disconnect();
        return;
      }
      if (!container.clientWidth || !container.clientHeight) {
        return;
      }

      const page = viewer.getPageView(viewer.currentPageNumber - 1);
      const viewport = container.getBoundingClientRect();
      const bounds = page?.div.getBoundingClientRect();
      const pageInViewport = bounds?.width > 0 && bounds.height > 0 &&
        bounds.right > viewport.left && bounds.left < viewport.right &&
        bounds.bottom > viewport.top && bounds.top < viewport.bottom;

      if (!(viewer.currentScale > 0) || !pageInViewport) {
        viewer.currentScaleValue = "page-width";
        viewer.scrollPageIntoView({ pageNumber: viewer.currentPageNumber });
      }
      viewer.update();
    });
  };

  observer = new ResizeObserver(layout);
  observer.observe(container);
  layout();

  // Once a full page is drawn, PDF.js handles zoom and scrolling normally.
  app.eventBus.on("pagerendered", function onPageRendered(event) {
    if (event.cssTransform || event.isDetailView) {
      return;
    }
    app.eventBus.off("pagerendered", onPageRendered);
    observer.disconnect();
    cancelAnimationFrame(frame);
  });
}
