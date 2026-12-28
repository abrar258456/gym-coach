// Copies the shared exercise library next to the compiled code (deploy uploads only functions/).
const fs = require("fs");
const path = require("path");
fs.mkdirSync(path.join(__dirname, "../lib"), { recursive: true });
fs.copyFileSync(path.join(__dirname, "../../library/exercises.json"), path.join(__dirname, "../lib/exercises.json"));
