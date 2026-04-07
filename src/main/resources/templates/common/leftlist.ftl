<div id="smallDiv"
	style="width: 3%; background: var(--bg-secondary); float: left; display: none; border-right: 1px solid var(--border-color);">
	<div style="text-align: center; height: 50px; padding-top: 7px; background: var(--primary-color);">
		<a href="#"><img src="images/logo_1.png" /></a>
	</div>
	<div class="list-left sidebar"
		style="width: 100%; background: var(--bg-secondary);">
		<div style="padding: 10px 0 20px 6px; text-align: center;">
			<img src="/image/${(user.imgPath)!'/timg.jpg'}"
				style="width: 32px; height: 32px; border-radius: 50%; border: 2px solid var(--border-color);" />
		</div>
		<ul class="list-group sidebar-menu">
			<li><a href="#"><span class="glyphicon glyphicon-asterisk"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-education"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-user"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-time"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-hourglass"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-bell"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-envelope"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-flag"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-calendar"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-plane"></span></a>
			</li>
			<li><a href="#"><span
					class="glyphicon glyphicon-folder-open"></span></a></li>
			<li><a href="#"><span class="glyphicon glyphicon-edit"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-earphone"></span></a>
			</li>
			<li><a href="#"><span class="glyphicon glyphicon-comment"></span></a>
			</li>
		</ul>
	</div>
</div>
<!--把最顶上左侧的logo，栅格系统分2份-->
<div class="col-lg-2 col-md-2 smallDiv sidebar"
	style="padding: 0; margin: 0; display: block; background: var(--bg-secondary); border-right: 1px solid var(--border-color);">
	<div class="col-md-12" style="background: var(--primary-color); height: 50px; display: flex; align-items: center; justify-content: center;">
		<a href="index" class="navbar-brand" style="padding: 8px 40px;"><img
			src="images/logo.png" /></a>
	</div>
	<div class="col-md-12 list-left sidebar"
		style="background: var(--bg-secondary); height: 845px; padding: 20px 0;">
		<div class="user-panel" style="padding: 0 20px 20px; border-bottom: 1px solid var(--border-color); margin-bottom: 20px;">
			<div class="pull-left">
				<img src="/image/${(user.imgPath)!'/timg.jpg'}" class="img-circle user-image-left" style="width: 45px; height: 45px; border: 2px solid var(--border-color);" />
			</div>
			<div class="pull-left info" style="margin-left: 12px;">
				<p style="color: var(--text-primary); line-height: 1.5; margin: 0;">
					<span style="font-weight: 600;">${user.userName}</span><br> <small><span
						class="glyphicon glyphicon-record" style="color: #10b981;">
					</span> <span style="color: var(--text-muted);">在线</span></small>
				</p>
			</div>
		</div>
		<div class="thistable">
			<#include "/common/leftlists.ftl">
		</div>
	</div>
</div>
