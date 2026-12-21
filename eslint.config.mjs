import { defineConfig, globalIgnores } from "eslint/config";
import eslint from "@eslint/js";
import tseslint from "typescript-eslint";
import globals from "globals";
import eslintPluginUnicorn from "eslint-plugin-unicorn";
import { importX } from "eslint-plugin-import-x";
import eslintPluginPrettierRecommended from "eslint-plugin-prettier/recommended";
// eslint-disable-next-line import-x/default
import tsParser from "@typescript-eslint/parser";

export default defineConfig(
  globalIgnores(["target", ".claude"]),

  eslint.configs.recommended,
  tseslint.configs.recommended,
  eslintPluginUnicorn.configs.recommended,
  eslintPluginPrettierRecommended,
  importX.flatConfigs.recommended,
  importX.flatConfigs.typescript,

  {
    files: ["**/*.{js,mjs,cjs,ts}"],
    languageOptions: {
      parser: tsParser,
      ecmaVersion: "latest",
      sourceType: "module",
    },
  },

  {
    languageOptions: {
      globals: {
        ...globals.browser,
      },
    },
    rules: {
      radix: "error",
      "require-await": "error",
      eqeqeq: "error",
      "unicorn/filename-case": [
        "error",
        {
          cases: {
            camelCase: true,
            pascalCase: true,
            kebabCase: true,
          },
        },
      ],
      // public methods (e.g. custom element lifecycle callbacks) before private helpers
      "unicorn/consistent-class-member-order": [
        "error",
        {
          order: [
            "static-field",
            "static-block",
            "static-method",
            "private-field",
            "public-field",
            "constructor",
            "public-method",
            "private-method",
          ],
        },
      ],
      // module-level state in single-instance browser scripts is intended
      "unicorn/no-top-level-assignment-in-function": "off",
      // getHTML() is not supported by jsdom and setHTML() is not baseline yet
      "unicorn/prefer-dom-node-html-methods": "off",
      "import-x/no-named-as-default": "off",
      "import-x/no-named-as-default-member": "off",
    },
  },

  {
    files: ["*config.mjs"],
    languageOptions: {
      globals: {
        ...globals.node,
      },
    },
    rules: {
      // import/no-unresolved fails for eslint config file. I don't know why... therefore disable it :shrug:
      "import/no-unresolved": "off",
    },
  },

  {
    files: ["*config.js"],
    languageOptions: {
      globals: {
        ...globals.node,
      },
    },
    rules: {
      "@typescript-eslint/no-require-imports": "off",
      "unicorn/prefer-module": "off",
    },
  },
);
