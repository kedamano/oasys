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

  var form = document.getElementById('login-form');
  if (form) {
    form.addEventListener('submit', function (event) {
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
})();
