// upgrades the like forms to fetch() so the page doesn't reload every single time (annoying)
// without js the forms still work as normal posts.

document.querySelectorAll(".like-form").forEach((form) => { // selects all "like-form"s
  form.addEventListener("submit", async (event) => { // adds async listener
    event.preventDefault(); // prevents refresh
    const button = form.querySelector(".like-btn"); // creates button
    button.disabled = true; // keeps button disabled for now

	// posts like button info as json
    try {
      const response = await fetch(form.action, { // 
        method: "POST",
        credentials: "same-origin",
        headers: {
          Accept: "application/json",
          "Content-Type": "application/x-www-form-urlencoded",
        },
        body: new URLSearchParams(new FormData(form)),
      });

      if (response.status === 401) {
        // not signed in: go to login, and come back to this project afterwards
        window.location.href =
          "/login?next=" + encodeURIComponent(form.dataset.next || "/");
        return;
      }
      if (!response.ok) throw new Error("like failed: " + response.status);

      const { liked, count } = await response.json();
      button.classList.toggle("liked", liked);
      button.setAttribute("aria-pressed", String(liked));
      button.querySelector(".like-heart").textContent = liked
        ? "\u2665" // filled heart
        : "\u2661"; // hollow heart
      button.querySelector(".like-count").textContent = count;
    } catch (err) {
      console.error(err);
      form.submit(); // fall back to a normal post
    } finally {
      button.disabled = false; // after everything is working, enable the button
    }
  });
});
