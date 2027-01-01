<picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/logo-dark-muted.svg"><img src="docs/assets/logo-light.svg" width="200" alt="Malu"></picture>

Malu is an Android app for Home Assistant dashboards. The idea is that it should feel like an actual app and load in less than a second.

<a href="https://github.com/hazymorning/Malu/releases/latest"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/download-dark-aubergine.svg"><img src="docs/assets/download-light.svg" width="236" alt="Download for Android"></picture></a><br>
<sub>Only needed for the [installation](#installation).</sub>

<br>
<p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/screens-dark.webp">
    <img src="docs/assets/screens-light.webp" alt="Screenshots: home, music, a room and the thermostat" width="100%">
  </picture>
</p>


## But... Why?

Mostly out of annoyance that controlling things isn't fast and smooth enough. My old dashboard, [Origami](https://github.com/hazymorning/origami), is a classic Home Assistant dashboard with cards, helpers and so on. I liked how it looked, and in Chrome it was pretty fast. But it was so slow and clunky in the companion app. So I tried a few prototypes, and the approach used in Malu is the one that worked best.

## How it works

The dashboard itself is made of small modules that can be edited or shared, kind of like a simple website builder with a code editor. Malu is just the app around it that connects everything to Home Assistant.

## More

<details>
<summary><b>Features</b></summary>

<br>

- A complete dashboard, built from your areas and devices, if you don't want to start from scratch
- Ready-made modules for lights, climate, media, cameras and more
- Rearrange, hide or edit modules right on the dashboard
- Write down what you'd like to have, and the AI app you already use builds it: a card, a page, a style or a whole dashboard. Malu hands over your wish with everything it takes and shows the answer as a preview, right where it belongs
- Code editor with search and replace, a live preview and suggestions for your entities
- Share and import modules as files, or back up everything at once
- Works with a local address at home and a remote one when you're out
- Light and dark mode, your own fonts, English and German

</details>
<details>
<summary><b>Example</b></summary>

<br>

A card can be this short. A tile knows its device, so a tap switches the light, dragging dims it and holding it opens the details:

```html
<card title="Kitchen">
  <tile entity="light.kitchen">Light</tile>
  <tile entity="sensor.kitchen_temperature">Temperature</tile>
</card>
```

Around that it's just HTML, CSS and JavaScript, so a card can look and work any way you like:

```html
<card title="Washing machine">
  <box when="sensor.washer=running">
    <big>{{ sensor.washer_done | left }}</big>
    <p>until the washing is done</p>
  </box>
</card>
```

And a style changes the whole dashboard:

```css
:root { --page: #101820; --lamp: gold; }
```

Everything else the format can do is described [here](app/src/main/res/raw/wish.md). It's what your AI gets to read, too.

</details>
<a id="installation"></a>
<details>
<summary><b>Installation</b></summary>

<br>

Malu needs Android 10 or newer and a Home Assistant server. The dashboard runs in Android System WebView, which needs to be version 118 or newer.

You can download the APK from the [latest release](https://github.com/hazymorning/Malu/releases/latest). When you open the app for the first time, it looks for Home Assistant on your network and lets you sign in. After that you can start with the ready-made dashboard or with an empty one. Updates can be installed from within the app.

</details>
<details>
<summary><b>Privacy</b></summary>

<br>

The app connects to your Home Assistant and to GitHub, where it checks for updates. It does that when the app starts, which you can turn off, or when you check yourself in the settings. If your dashboard loads pictures, fonts or scripts from the internet, the servers they come from see your IP address. There are no ads, no analytics and no crash reports. More in [PRIVACY.md](PRIVACY.md).

</details>
<details>
<summary><b>Security</b></summary>

<br>

A dashboard can run scripts and control your home, so you should only import modules and scripts you trust. Anything that changes something in your home only runs right after a tap on the dashboard and never from a script on its own, and the editor's preview only reads. Your Home Assistant login is stored encrypted and the dashboard can't read it. Plain http is only used on networks you confirmed as your home network, and everywhere else the app needs https. A local address with its own certificate is only trusted once you confirm its fingerprint. Updates are only installed if they are signed with the same key as the app.

If you find a security problem, please start a [discussion](https://github.com/hazymorning/Malu/discussions) and only mention that you found one, without the details.

</details>
<details>
<summary><b>Use of AI</b></summary>

<br>

Malu is built with the help of Ai tools.

</details>

<details>
<summary><b>Open source</b></summary>

<br>

Malu is free and open source and will stay that way. If you'd like to help with it, pull requests are very welcome, and so are ideas and questions in the [discussions](https://github.com/hazymorning/Malu/discussions). It's also great if you share a module or a whole dashboard that you made. For bigger changes it's best to start a discussion first, so that nobody does work for nothing.

</details>
