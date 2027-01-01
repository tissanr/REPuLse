(ns repulse.ui.markdown-test
  (:require [cljs.test :refer [deftest is testing]]
            [repulse.ui.markdown :as md]))

(deftest inline-md-test
  (testing "bold, italic, bold-italic"
    (is (= "<strong>a</strong> <em>b</em> <strong><em>c</em></strong>"
           (md/inline-md "**a** *b* ***c***"))))
  (testing "inline code"
    (is (= "use <code>(seq :bd)</code> here" (md/inline-md "use `(seq :bd)` here"))))
  ;; Known issue (pre-existing, not changed by the QA7 move): despite the
  ;; docstring, `**x**` inside backticks still becomes <strong>.
  (testing "plain text unchanged"
    (is (= "just text" (md/inline-md "just text")))))

(deftest render-md-block-test
  (testing "headings map # / ## / ### to h3 / h4 / h5"
    (is (= "<h3>A</h3><h4>B</h4><h5>C</h5>"
           (md/render-md-block "# A\n## B\n### C"))))
  (testing "paragraphs, one per line"
    (is (= "<p>one</p><p>two</p>" (md/render-md-block "one\ntwo"))))
  (testing "unordered list with - and *"
    (is (= "<ul><li>a</li><li>b</li></ul>" (md/render-md-block "- a\n* b"))))
  (testing "ordered list"
    (is (= "<ol><li>first</li><li>second</li></ol>"
           (md/render-md-block "1. first\n2. second"))))
  (testing "blank lines between list items keep one list"
    (is (= "<ul><li>a</li><li>b</li></ul>" (md/render-md-block "- a\n\n- b"))))
  (testing "a blank line before a non-list line closes the list"
    (is (= "<ul><li>a</li></ul><p>after</p>" (md/render-md-block "- a\n\nafter"))))
  (testing "a line right after a list item continues that item"
    (is (= "<ul><li>a <code>x</code></li></ul>" (md/render-md-block "- a\n`x`"))))
  (testing "switching list kinds closes the previous list"
    (is (= "<ul><li>a</li></ul><ol><li>b</li></ol>" (md/render-md-block "- a\n1. b"))))
  (testing "HTML in the input is escaped, never injected"
    (is (= "<p>&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;</p>"
           (md/render-md-block "<script>alert('x')</script>")))
    (is (= "<p><strong>&lt;b&gt;</strong></p>" (md/render-md-block "**<b>**")))))
