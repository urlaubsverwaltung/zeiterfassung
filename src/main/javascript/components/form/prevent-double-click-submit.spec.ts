import { afterEach, beforeAll, describe, expect, test } from "vitest";
import { initPreventDoubleClickSubmit } from "./prevent-double-click-submit";

describe("DoubleClickSubmitGuard", () => {
  beforeAll(() => {
    initPreventDoubleClickSubmit();
  });

  afterEach(() => {
    document.body.replaceChildren();
  });

  test("disables submitter on form submit", async () => {
    document.body.innerHTML = `
      <form action="#">
        <button type="submit">Submit</button>
      </form>
    `;

    const button = document.querySelector("button")!;

    expect(button.getAttribute("disabled")).toBeNull();

    button.click();

    // attribute is added after end of event loop
    // to avoid not sending button attributes in form post
    await new Promise((resolve) => setTimeout(resolve, 0));

    expect(button.getAttribute("disabled")).toBe("");
  });

  test("does not disable submitter on form submit when defaultPrevented", () => {
    document.body.innerHTML = `
      <form action="#">
        <button type="submit">Submit</button>
      </form>
    `;

    let isCalled = false;

    document
      .querySelector("form")!
      .addEventListener("submit", function (event) {
        event.preventDefault();
        isCalled = true;
      });

    const button = document.querySelector("button")!;

    button.click();

    expect(button.getAttribute("disabled")).toBeNull();
    expect(isCalled).toBe(true);
  });
});
