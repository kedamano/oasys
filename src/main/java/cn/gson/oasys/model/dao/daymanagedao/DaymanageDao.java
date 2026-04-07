package cn.gson.oasys.model.dao.daymanagedao;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import cn.gson.oasys.model.entity.schedule.ScheduleList;
import cn.gson.oasys.model.entity.user.User;

public interface DaymanageDao extends JpaRepository<ScheduleList,Long>{
	
	List<ScheduleList> findByUser(User user);
	
	@Query("SELECT s FROM ScheduleList s JOIN s.users u WHERE u IN :users")
	List<ScheduleList> findByUsers(@Param("users") List<User> users);
	
	@Query("SELECT s FROM ScheduleList s JOIN s.users u WHERE u IN :users")
	Page<ScheduleList> findByUsers(@Param("users") List<User> users,Pageable pa);
	
	Page<ScheduleList> findByUser(User user,Pageable pa);
	
	@Query("SELECT s FROM ScheduleList s JOIN s.users u WHERE s.user = :user AND u IN :users")
	Page<ScheduleList> findByUserAndUsers(@Param("user") User user, @Param("users") List<User> users, Pageable pa);
}
