package com.topicmatching.user;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.common.transaction.WriteTransaction;
import com.topicmatching.common.web.PageQuery;
import com.topicmatching.oplog.EntityType;
import com.topicmatching.oplog.OperationLog;
import com.topicmatching.oplog.OperationLogService;
import com.topicmatching.oplog.OperationType;

import lombok.RequiredArgsConstructor;

/** Accounts. They are disabled, never deleted (decision 0014, item 6). */
@Service
@RequiredArgsConstructor
public class UserService {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final OperationLogService operationLogService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public SysUser get(long id) {
        return requireFound(userMapper.selectById(id));
    }

    /** Finds an account by user name, ignoring case as the unique key does. */
    @Transactional(readOnly = true)
    public Optional<SysUser> getByUsername(String username) {
        return Optional.ofNullable(userMapper.selectByUsername(username));
    }

    /** Those of the user names that belong to an account, ignoring case like {@link #getByUsername}. */
    @Transactional(readOnly = true)
    public List<String> listTaken(Collection<String> usernames) {
        return userMapper.selectUsernames(usernames);
    }

    @Transactional(readOnly = true)
    public List<SysUser> list(UserQuery query, PageQuery page) {
        return userMapper.selectPage(query, page);
    }

    @Transactional(readOnly = true)
    public long count(UserQuery query) {
        return userMapper.count(query);
    }

    @Transactional(readOnly = true)
    public int countByRole(Role role) {
        return userMapper.countByRole(role);
    }

    /** Creates an enabled account on behalf of the system, when the application starts. */
    @Transactional
    public SysUser save(String username, String password, Role role) {
        return insert(username, password, role, null);
    }

    /** Creates an enabled account. */
    @WriteTransaction
    public SysUser save(String username, String password, Role role, long actorId) {
        return insert(username, password, role, actorId);
    }

    /**
     * Generates a password for each account and hashes it. One hash takes up to 0.1 s of a processor by design, so
     * all processors work on them, and the caller must not hold a transaction meanwhile.
     */
    @Transactional(propagation = Propagation.NEVER)
    public List<NewAccount> generateAccounts(List<String> usernames) {
        return usernames.parallelStream().map(username -> {
            String password = PasswordGenerator.generate();
            return new NewAccount(username, password, passwordEncoder.encode(password));
        }).toList();
    }

    /** Creates enabled accounts and returns their ids by user name. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<String, Long> saveAll(List<NewAccount> accounts, Role role, long actorId) {
        if (accounts.isEmpty()) {
            return Map.of();
        }
        List<SysUser> users = accounts.stream()
                .map(account -> enabledUser(account.username(), account.passwordHash(), role)).toList();
        try {
            userMapper.insertAll(users);
        } catch (DuplicateKeyException ex) {
            // Created by another transaction after the caller checked the user names. Reported as a lock failure,
            // so that the whole transaction is repeated and the caller finds the account.
            throw new PessimisticLockingFailureException("A user name has just been taken", ex);
        }
        operationLogService.saveAll(users.stream().map(user -> creationLog(user, actorId)).toList());
        return users.stream().collect(Collectors.toMap(SysUser::getUsername, SysUser::getId));
    }

    /** The caller has to end the sessions of the account afterwards, see {@code SessionService}. */
    @WriteTransaction
    public SysUser updatePassword(long id, String password, long actorId) {
        SysUser user = requireFound(find(userMapper.selectForUpdate(List.of(id)), id));
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setUpdatedAt(clock.instant());
        userMapper.update(user);
        operationLogService.save(log(user, actorId, OperationType.RESET_PASSWORD).build());
        return user;
    }

    /** The caller has to end the sessions of the account afterwards, see {@code SessionService}. */
    @WriteTransaction
    public SysUser disable(long id, long actorId) {
        if (id == actorId) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "不能停用自己的账号");
        }
        // Also locks the administrator's own account: two of them who disable each other at the same moment
        // would otherwise leave nobody
        List<SysUser> accounts = userMapper.selectForUpdate(List.of(id, actorId));
        if (!find(accounts, actorId).isEnabled()) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        SysUser user = requireFound(find(accounts, id));
        if (!user.isEnabled()) {
            if (user.getDisabledBy() != null && user.getDisabledBy() == actorId) {
                return user;
            }
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "账号已停用");
        }

        user.setEnabled(false);
        user.setDisabledBy(actorId);
        user.setUpdatedAt(clock.instant());
        userMapper.update(user);
        operationLogService.save(log(user, actorId, OperationType.DISABLE_ACCOUNT)
                .before(Map.of("enabled", true)).after(Map.of("enabled", false)).build());
        return user;
    }

    private SysUser insert(String username, String password, Role role, Long actorId) {
        SysUser user = enabledUser(username, passwordEncoder.encode(password), role);
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "用户名已被使用",
                    List.of(new ErrorItem("username", "与已有账号重复")));
        }
        operationLogService.save(creationLog(user, actorId));
        return user;
    }

    private SysUser enabledUser(String username, String passwordHash, Role role) {
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordHash);
        user.setRole(role);
        user.setEnabled(true);
        user.setCreatedAt(clock.instant());
        user.setUpdatedAt(user.getCreatedAt());
        return user;
    }

    private static OperationLog creationLog(SysUser user, Long actorId) {
        return log(user, actorId, OperationType.CREATE_ACCOUNT)
                .after(Map.of("role", user.getRole(), "enabled", true)).build();
    }

    /** The user name is a student or staff number, so the log gets the id only. */
    private static OperationLog.OperationLogBuilder log(SysUser user, Long actorId, OperationType action) {
        return OperationLog.builder().actorId(actorId).action(action)
                .entityType(EntityType.ACCOUNT).entityId(user.getId());
    }

    private static SysUser find(List<SysUser> accounts, long id) {
        return accounts.stream().filter(user -> user.getId() == id).findFirst().orElse(null);
    }

    private static SysUser requireFound(SysUser user) {
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return user;
    }
}
