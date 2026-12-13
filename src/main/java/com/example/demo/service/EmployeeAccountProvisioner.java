package com.example.demo.service;

import com.example.demo.entity.AppRole;
import com.example.demo.entity.Employee;
import com.example.demo.entity.UserAccount;
import com.example.demo.repository.RoleRepository;
import com.example.demo.repository.UserAccountRepository;
import com.example.demo.security.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

@Service
public class EmployeeAccountProvisioner {
    private final UserAccountRepository userAccountRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    public EmployeeAccountProvisioner(
            UserAccountRepository userAccountRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userAccountRepository = userAccountRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public static String normalizeUsername(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    public String validateNameForAccount(String employeeName) {
        if (employeeName == null || employeeName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Employee name is required");
        }
        if (employeeName.contains(":")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Employee name must not contain ':'"
            );
        }

        String username = normalizeUsername(employeeName);
        if (username.isEmpty() || username.length() > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Employee name must be at most 100 characters without spaces"
            );
        }
        if (userAccountRepository.existsByNormalizedUsername(username)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An account already uses this employee name; employee names used as usernames must be unique"
            );
        }
        return username;
    }

    @Async
    public void createAccount(Employee employee, String username) {
        long tenantId = employee.getTenantId() != null ? employee.getTenantId() : TenantContext.currentTenantIdOrDefault();
        UserAccount account = new UserAccount();
        account.setTenantId(tenantId);
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(username));
        account.setRole(AppRole.EMPLOYEE);
        if (employee.getType() != null && !employee.getType().isBlank()) {
            roleRepository.findByTenantIdAndNameIgnoreCase(tenantId, employee.getType().trim())
                    .ifPresent(role -> account.setRoleId(role.getId()));
        }
        account.setEmployeeId(employee.getId());
        account.setEnabled(true);
        userAccountRepository.save(account);
    }

    public void syncRole(Employee employee) {
        userAccountRepository.findByEmployeeId(employee.getId()).ifPresent(account -> {
            long tenantId = employee.getTenantId() != null
                    ? employee.getTenantId()
                    : TenantContext.currentTenantIdOrDefault();
            Long roleId = employee.getType() == null || employee.getType().isBlank()
                    ? null
                    : roleRepository.findByTenantIdAndNameIgnoreCase(tenantId, employee.getType().trim())
                            .map(role -> role.getId())
                            .orElse(null);
            account.setRoleId(roleId);
            userAccountRepository.save(account);
        });
    }

    public void deleteAccount(Integer employeeId) {
        userAccountRepository.deleteByEmployeeId(employeeId);
    }
}
