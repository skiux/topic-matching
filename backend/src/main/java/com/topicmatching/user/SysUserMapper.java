package com.topicmatching.user;

import java.util.Collection;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.common.web.PageQuery;

@Mapper
interface SysUserMapper {

    SysUser selectById(long id);

    SysUser selectByUsername(String username);

    List<String> selectUsernames(@Param("usernames") Collection<String> usernames);

    /** Locks the accounts in the order of their ids. */
    List<SysUser> selectForUpdate(@Param("ids") List<Long> ids);

    List<SysUser> selectPage(@Param("query") UserQuery query, @Param("page") PageQuery page);

    long count(@Param("query") UserQuery query);

    int countByRole(Role role);

    /** Inserts the account and sets its generated id. */
    int insert(SysUser user);

    /** Like {@link #insert}, with one statement for all accounts. */
    int insertAll(@Param("users") List<SysUser> users);

    /** Updates everything that can change: password, enabled and by whom it was disabled. */
    int update(SysUser user);
}
