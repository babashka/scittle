#!/usr/bin/env bb

(require '[babashka.fs :as fs]
         '[babashka.tasks :refer [shell]])

(fs/create-dirs "gh-pages")

(fs/copy "resources/public/index.html" "gh-pages"
         {:replace-existing true})

(fs/copy "resources/public/base.html" "gh-pages"
         {:replace-existing true})

(fs/copy "resources/public/tictactoe.html" "gh-pages"
         {:replace-existing true})

(fs/copy "resources/public/bookmarklet.html" "gh-pages"
         {:replace-existing true})

(fs/copy "resources/public/wordle.html" "gh-pages"
         {:replace-existing true})

(fs/copy "resources/public/disable_auto_eval.html" "gh-pages"
         {:replace-existing true})

(fs/copy "resources/public/codemirror.html" "gh-pages"
         {:replace-existing true})

(fs/copy "resources/public/replicant_tictactoe.html" "gh-pages"
        {:replace-existing true})

(fs/copy "resources/public/helitorus.html" "gh-pages"
         {:replace-existing true})

(fs/copy "resources/public/honeysql.html" "gh-pages"
         {:replace-existing true})

(def html-source-dir (fs/file "resources" "public" "html"))
(def html-target-dir (fs/file "gh-pages" "html"))
(fs/create-dirs html-target-dir)
(doseq [html ["export.html" "reagent.html" "cljs-ajax.html"]]
  (fs/copy (fs/file html-source-dir html) html-target-dir
           {:replace-existing true}))

(def style-source-dir (fs/file "resources" "public" "css"))
(def style-target-dir (fs/file "gh-pages" "css"))
(fs/create-dirs style-target-dir)
(fs/copy "resources/public/css/style.css" style-target-dir
         {:replace-existing true})

(def js-source-dir (fs/file "resources" "public" "js"))
(def js-target-dir (fs/file "gh-pages" "js"))
(fs/create-dirs js-target-dir)

(println "Compiling CLJS")
(shell "bb prod")

(fs/copy "resources/public/js/report.html" "gh-pages"
         {:replace-existing true})

(def index-file (fs/file "gh-pages" "index.html"))

(def cljs-source-dir (fs/file "resources" "public" "cljs"))
(def cljs-target-dir (fs/file "gh-pages" "cljs"))
(fs/create-dirs cljs-target-dir)

(run! (fn [f]
        (println "Copying" (str f))
        (fs/copy f
                 cljs-target-dir
                 {:replace-existing true}))
      (fs/glob cljs-source-dir "*.cljs"))

(println "Copying dir resources/public/cljs/replicant_tictactoe")
(fs/copy-tree (fs/file cljs-source-dir "replicant_tictactoe") (fs/file cljs-target-dir "replicant_tictactoe") {:replace-existing true})

(run! (fn [f]
        (println "Copying" (str f))
        (fs/copy f
                 js-target-dir
                 {:replace-existing true}))
      (fs/glob js-source-dir "scittle*.js"))

(defn with-gh-pages
  ([cmd] (with-gh-pages {} cmd))
  ([opts cmd] (shell (assoc opts :dir "gh-pages") cmd)))
(with-gh-pages "git add .")
(when-not (zero? (:exit (with-gh-pages {:continue true} "git diff --cached --quiet")))
  (with-gh-pages "git commit -m 'update build'"))
(with-gh-pages "git push origin gh-pages")

nil
