package com.example.bankcards.dto;

import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.UserStatus;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort.Order;

/**
 * The filters and the page of the list of users, each optional.
 *
 * @param role only users of this role
 * @param status only users in this status
 * @param username only users whose name starts with this text, in any case
 * @param page the page's number, from 0
 * @param size the most users a page holds, from 1 to 100
 * @param sort the properties to sort by, each optionally followed by asc or desc
 */
public record UserListRequest(
    @Parameter(description = "Only users of this role") @Nullable Role role,
    @Parameter(description = "Only users in this status") @Nullable UserStatus status,
    @Parameter(
            description = "Only users whose name starts with this text, in any case",
            example = "an")
        @Nullable
        @ValidUsernamePrefix
        String username,
    @Parameter(
            description = "The page's number, from 0 to " + PageMapper.MAX_PAGE + "; 0 by default")
        @Nullable
        @Min(0)
        @Max(PageMapper.MAX_PAGE)
        Integer page,
    @Parameter(description = "The most users a page holds; 20 by default")
        @Nullable
        @Min(1)
        @Max(PageMapper.MAX_SIZE)
        Integer size,
    @Parameter(
            description =
                "username or registeredAt, each optionally followed by asc or desc; repeatable."
                    + " By username ascending unless given; ties are ordered by identifier",
            example = "registeredAt,desc")
        @Nullable
        @ValidSort({UserListRequest.USERNAME, UserListRequest.REGISTERED_AT})
        List<String> sort) {

  static final String USERNAME = "username";
  static final String REGISTERED_AT = "registeredAt";

  /** The page asked for, sorted by name unless the request says otherwise. */
  public PageRequest pageRequest() {
    return PageMapper.pageRequest(page, size, sort, Order.asc(USERNAME));
  }
}
