/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// 保存してあるテーマを、画面が出る前に <html> に付ける。名前は make-you-chic-ui の ThemeProvider と同じ。
;(function () {
  var root = document.documentElement
  function read(key) {
    try {
      return localStorage.getItem('design-system-' + key)
    } catch {
      return null
    }
  }
  var theme = read('theme')
  if (theme === null) theme = matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
  if (theme === 'dark') root.setAttribute('data-theme', 'dark')
  ;['brand', 'font-family', 'font-size'].forEach(function (key) {
    var value = read(key)
    if (value !== null) root.setAttribute('data-' + key, value)
  })
})()
