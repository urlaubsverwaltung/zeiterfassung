export class ReportUserSelect extends HTMLAnchorElement {
  connectedCallback() {
    const href = this.getAttribute("href") as string;
    const targetElement = document.querySelector(href) as HTMLElement;

    this.setAttribute("aria-haspopup", "true");
    this.setAttribute("aria-expanded", "false");

    let isExpanded = false;

    targetElement.classList.add(
      "absolute",
      "top-full",
      "left-0",
      "shadow-xl",
      "rounded-lg",
      "bg-white",
      "p-6",
      "transition-all",
      "origin-top",
      "scale-y-0",
      "opacity-0",
      "overflow-hidden",
      "z-40",
      "border",
      "border-gray-100",
      "mt-1",
      "dark:bg-zinc-950",
      "dark:border-zinc-700",
    );

    const hidePopup = () => {
      isExpanded = false;
      targetElement.classList.remove("scale-y-100", "opacity-100");
      targetElement.addEventListener(
        "transitionend",
        () => {
          targetElement.dataset.jsHidden = "";
        },
        { once: true },
      );
    };

    document.body.addEventListener("click", (event) => {
      const target = event.target as HTMLElement;
      if (
        isExpanded &&
        target !== targetElement &&
        target !== this &&
        !this.contains(target) &&
        !targetElement.contains(target)
      ) {
        hidePopup();
      }
    });

    document.addEventListener("keydown", (event) => {
      if (isExpanded && event.key === "Escape") {
        hidePopup();
      }
    });

    this.addEventListener("click", (event) => {
      event.preventDefault();

      isExpanded = !isExpanded;

      this.setAttribute("aria-expanded", isExpanded ? "true" : "false");

      if (isExpanded) {
        delete targetElement.dataset.jsHidden;
        setTimeout(() => {
          targetElement.classList.add("scale-y-100", "opacity-100");
        }, 0);
      } else {
        hidePopup();
      }
    });
  }
}

customElements.define("z-report-user-select", ReportUserSelect, {
  extends: "a",
});
