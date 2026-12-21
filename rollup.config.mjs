import { rimraf } from "rimraf";
import postcss from "rollup-plugin-postcss";
import resolve from "@rollup/plugin-node-resolve";
import commonjs from "@rollup/plugin-commonjs";
import typescript from "@rollup/plugin-typescript";
import terser from "@rollup/plugin-terser";
import glob from "fast-glob";

const paths = {
  src: "src/main/javascript",
  dist: "target/classes/static/assets",
};

export default {
  input: {
    "custom-elements-polyfill": `@ungap/custom-elements`,
    ...inputFiles(),
  },
  output: {
    dir: paths.dist,
    format: "es",
    sourcemap: true,
    manualChunks(id) {
      if (/\/node_modules\/(@duetds\/date-picker|@stencil\/core)\//.test(id)) {
        return "duet-date-picker";
      }
      if (id.includes("/node_modules/date-fns/")) {
        return "date-fns";
      }
    },
  },
  plugins: [
    {
      name: "clean",
      buildStart() {
        rimraf.sync(paths.dist);
      },
    },
    postcss(),
    resolve({
      preferBuiltins: false,
      browser: true,
    }),
    commonjs(),
    typescript({ compilerOptions: { inlineSources: true } }),
    process.env.NODE_ENV === "production" && terser(),
  ],
};

function inputFiles() {
  const files = glob.sync(`${paths.src}/bundles/*.ts`);
  return Object.fromEntries(files.map((file) => [entryName(file), file]));
}

function entryName(file) {
  const filename = file.slice(Math.max(0, file.lastIndexOf("/") + 1));
  return filename.slice(0, Math.max(0, filename.lastIndexOf(".")));
}
