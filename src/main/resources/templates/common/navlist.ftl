<div class="col-md-12" style="background: var(--bg-secondary);">
	<!--导航栏左侧按钮，-->
	<ul class="nav navbar-nav navbar-left" style="margin-left: -15px;">
		<li><a href="#" style="color: var(--text-secondary);"><span
				class="glyphicon glyphicon-menu-hamburger"></span></a></li>
	</ul>
	<!--右侧导航栏-->
	<ul class="nav navbar-nav navbar-right">
		<li><a href="javascript:changepath('/infromlist');" style="color: var(--text-secondary);"><span
				class="glyphicon glyphicon-bell"></span>
				<#if notice==0>
					<span class="badge" style="background: var(--primary-color);"></span>
				<#else>
					<span class="badge" style="background: var(--primary-color);">${(notice)!''}</span>
				</#if>
				</a>
		</li>
		<li><a href="javascript:changepath('/mail');" style="color: var(--text-secondary);"><span
				class="glyphicon glyphicon-envelope"></span>
				<#if mail==0>
					<span class="badge" style="background: #faad14;"></span>
				<#else>
					<span class="badge" style="background: #faad14;">${(mail)!''}</span>
				</#if>
				</a>
		</li>
		<li><a href="javascript:changepath('/mytask');" style="color: var(--text-secondary);"><span
				class="glyphicon glyphicon-flag"></span>
				<#if task==0>
					<span class="badge" style="background: #ff4d4f;"></span>
				<#else>
					<span class="badge" style="background: #ff4d4f;">${(task)!''}</span>
				</#if>
				</a>
		</li>
		<li class="dropdown">
		<!--设置导航栏头像面板--> 
		<a href="#" data-toggle="dropdown" style="color: var(--text-secondary);">
				<img src="/image/${(user.imgPath)!'/timg.jpg'}" class="user-image" /> <span>${user.userName}</span>
		</a> <!--设置点击按钮弹出用户面板层-->
			<ul class="dropdown-menu" style="padding:0;">
				<li class="user-header" style="background: var(--bg-tertiary); text-align: center; padding: 20px;">
					<img src="/image/${(user.imgPath)!'/timg.jpg'}"
						class="img-circle" style="width: 90px; height: 90px; border: 3px solid var(--border-color);" />
					<p style="color: var(--text-primary); margin-top: 10px;">
						<span>${user.dept.deptName} </span> / <span> ${user.role.roleName}</span><br> <small style="color: var(--text-muted);">${user.position.name}</small>
					</p></li>
				<li class="user-footer" style="padding: 10px;">
					<div class="pull-left">
						<a href="javascript:changepath('userpanel');" class="btn btn-default">用户面板</a>
					</div>
					<div class="pull-right">
						<a href="loginout" class="btn btn-danger">退出登录</a>
					</div>
				</li>
			</ul>
		</li>

		<li style="position: relative;"><a  id="history" data-toggle="dropdown" style="color: var(--text-secondary);"><span
				class="glyphicon glyphicon-time"></span></a>
				
		<ul id="historypanel" class="dropdown-menu"
				style="position: absolute; background-color: var(--bg-secondary);">
				<#include "/user/userlog.ftl"/>
		</ul>
	</li>
</ul>
</div>
<script>
	function changeemail(){
		var email=$('.badge-mail').text().trim();
		var emailNum=parseInt(email);
		if(emailNum>1){
			$('.badge-mail').text((emailNum-1));
		}else{
			$('.badge-mail').text("");
		}
	}
	function changeinformation(){
		var email=$('.badge-notice').text().trim();
		var emailNum=parseInt(email);
		if(emailNum>1){
			$('.badge-notice').text((emailNum-1));
		}else{
			$('.badge-notice').text("");
		}
	}
	//从右往左滑动效果
	$(function() {
		var num = 1;
		$("#history").click(function() {
			num++;
			if (num % 2 == 0) {
				$("#historypanel").css({ //从右边飞入，使用绝对定位来操作 
					"width" : "230px",
					"right" : "-230px"
				}).show().animate({
					"right" : "0"
				}, "fast");
			} else
				$("#historypanel").animate({
					"width" : "toggle"
				}, "slow");
			$('#historypanel').load('/userlogs');

		})
	})
</script>