(function () {
  var params = new URLSearchParams(window.location.search);
  var error = params.get('error');
  if (error) {
    var alertBox = document.getElementById('alert');
    var alertText = document.getElementById('alert-text');
    if (alertBox && alertText) {
      alertText.textContent = error;
      alertBox.classList.add('show');
    }
  }
  var userName = params.get('userName');
  if (userName) {
    var userNameInput = document.getElementById('userName');
    if (userNameInput) {
      userNameInput.value = userName;
    }
  }

  var captcha = document.getElementById('captcha');
  if (captcha) {
    captcha.addEventListener('click', function () {
      captcha.src = '/captcha?r=' + Date.now();
    });
  }

  function getCookie(name) {
    var prefix = name + '=';
    var parts = document.cookie.split(';');
    for (var i = 0; i < parts.length; i++) {
      var trimmed = parts[i].trim();
      if (trimmed.indexOf(prefix) === 0) {
        return decodeURIComponent(trimmed.slice(prefix.length));
      }
    }
    return '';
  }

  function ensureCsrfField(form) {
    var input = form.querySelector('input[name="_csrf"]');
    if (!input) {
      input = document.createElement('input');
      input.type = 'hidden';
      input.name = '_csrf';
      form.appendChild(input);
    }
    input.value = getCookie('XSRF-TOKEN') || '';
  }

  var form = document.getElementById('login-form');
  if (form) {
    ensureCsrfField(form);
    form.addEventListener('submit', function (event) {
      ensureCsrfField(form);
      var userNameValue = document.getElementById('userName').value.trim();
      var passwordValue = document.getElementById('password').value.trim();
      var codeValue = document.getElementById('code').value.trim();
      var alertBox = document.getElementById('alert');
      var alertText = document.getElementById('alert-text');
      function fail(message) {
        alertText.textContent = message;
        alertBox.classList.add('show');
        event.preventDefault();
        return false;
      }
      if (!userNameValue) return fail('请输入账号');
      if (!passwordValue) return fail('请输入密码');
      if (!codeValue) return fail('请输入验证码');
      var submit = document.getElementById('submit');
      submit.disabled = true;
      submit.textContent = '登录中...';
      return true;
    });
  }

  fetch('/api/auth/sso-config', { credentials: 'same-origin' })
    .then(function (response) {
      return response.ok ? response.json() : null;
    })
    .then(function (data) {
      if (!data || !data.enabled) {
        return;
      }
      var box = document.getElementById('sso-box');
      var button = document.getElementById('sso-btn');
      if (button && data.providerName) {
        button.textContent = '使用 ' + data.providerName + ' 登录';
      }
      if (box) {
        box.hidden = false;
      }
    })
    .catch(function () {});
})();
