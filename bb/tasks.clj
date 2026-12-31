(ns tasks
  (:require
   [babashka.fs :as fs]
   [babashka.process :as p]
   [babashka.tasks :refer [run shell]]
   [cheshire.core :as json]
   [clojure.string :as str]))

(defn- version []
  (:version (json/parse-string (slurp "package.json") true)))

(defn- out [& args]
  (str/trim (:out (apply p/shell {:out :string} args))))

(defn- ok? [& args]
  (zero? (:exit (apply p/shell {:out :string :err :string :continue true} args))))

(defn- check [pred msg]
  (when-not pred
    (throw (ex-info msg {:babashka/exit 1}))))

(defn changelog-section
  "Returns the body of the changelog section whose heading starts with heading, or nil if absent."
  [changelog heading]
  (let [lines (drop-while #(not (or (= heading %)
                                    (str/starts-with? % (str heading " "))))
                          (str/split-lines changelog))]
    (when (seq lines)
      (str/trim (str/join "\n" (take-while #(not (str/starts-with? % "## "))
                                           (rest lines)))))))

(defn- published? [version]
  (ok? "npm" "view" (str "scittle@" version) "version" "--prefer-online"))

(defn- check-release-build []
  (doseq [f (fs/glob "dist" "*.js")]
    (check (not (re-find #"cljs-runtime|SHADOW_ENV" (slurp (fs/file f))))
           (str f " is not an optimized build. Stop bb dev and retry."))))

(defn- preflight [bump]
  (check (= "main" (out "git branch --show-current")) "Not on the main branch")
  (check (str/blank? (out "git status --porcelain")) "The working tree is not clean")
  (shell "git fetch origin main")
  (check (ok? "git merge-base --is-ancestor origin/main HEAD") "main is behind origin/main")
  (check (ok? "npm whoami") "Not logged in to npm")
  (check (ok? "gh auth status") "Not logged in to GitHub")
  (when bump
    (check (not (str/blank? (changelog-section (slurp "CHANGELOG.md") "## Unreleased")))
           "CHANGELOG.md has no entries under ## Unreleased")))

(defn- bump-release []
  (shell "npm version patch --no-git-tag-version")
  (let [tag (str "v" (version))]
    (spit "CHANGELOG.md"
          (str/replace-first (slurp "CHANGELOG.md")
                             "## Unreleased"
                             (str "## " tag " (" (java.time.LocalDate/now) ")")))
    (shell "git add package.json package-lock.json CHANGELOG.md")
    (shell "git commit -m" tag)
    (shell "git tag -a" tag "-m" tag)))

(defn- npm-publish [version]
  (let [tag (str "v" version)]
    (check (and (ok? "git rev-parse --verify" (str "refs/tags/" tag))
                (= (out "git rev-parse HEAD") (out "git rev-parse" (str tag "^{commit}"))))
           (str "HEAD is not at tag " tag ". Use --bump to release a new version."))
    (run 'dist)
    (check-release-build)
    (shell "git push --atomic origin main" tag)
    (shell "npm publish")))

(defn- wait-for-npm [version]
  (loop [attempts 60]
    (when-not (published? version)
      (check (pos? attempts) (str "scittle " version " is not on npm yet. Retry with bb publish."))
      (println "Waiting for npm to serve scittle" version)
      (Thread/sleep 5000)
      (recur (dec attempts)))))

(defn replace-links
  "Returns s with the version in scittle CDN links and release links replaced by version."
  [s version]
  (str/replace s #"(scittle@|scittle/releases/tag/v)\d+\.\d+\.\d+" (str "$1" version)))

(defn- update-links [version]
  (doseq [f (str/split-lines
             (out "git grep -IlE" "scittle@[0-9]|scittle/releases/tag/v[0-9]"
                  "--" "README.md" "doc" "resources/public"))
          :let [old (slurp f)
                new (replace-links old version)]
          :when (not= old new)]
    (spit f new)
    (shell "git add" f))
  (when-not (ok? "git diff --cached --quiet")
    (shell "git commit -m" (str "Update CDN links to scittle " version)))
  (shell "git push origin main"))

(defn- github-release [version]
  (let [tag (str "v" version)]
    (when-not (ok? "gh release view" tag)
      (shell {:in (str "## Links\n\n" (str/trim (slurp "doc/links.md"))
                       "\n\n## Changes\n\n"
                       (changelog-section (slurp "CHANGELOG.md") (str "## " tag)))}
             "gh release create" tag "--verify-tag" "--title" tag "--notes-file" "-"))))

(defn publish
  "Publishes to npm, updates the CDN links, creates the GitHub release and updates GitHub pages.
  Without --bump, resumes the release of the version in package.json."
  {:org.babashka/cli {:spec {:bump {:coerce :boolean
                                    :desc "Run the tests and release a new patch version"}}
                      :restrict true}}
  [{:keys [bump]}]
  (preflight bump)
  (when bump
    (run 'test)
    (bump-release))
  (let [version (version)]
    (when-not (published? version)
      (npm-publish version)
      (wait-for-npm version))
    (update-links version)
    (github-release version)
    (run 'gh-pages)))
