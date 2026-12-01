package vn.rikkei.cinemabox.customer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import vn.rikkei.cinemabox.common.PageResponse;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class CustomerService {
    private static final Set<String> ALLOWED_MEMBER_LEVELS = Set.of("STANDARD", "GOLD");
    private static final String PHONE_REGEX = "^0\\d{9}$";
    private final CustomerRepository customerRepository;

    public CustomerService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    public CustomerResponse createCustomer(CustomerRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();

        String fullName = request.fullName() != null ? request.fullName().trim() : null;
        if (fullName == null || fullName.isEmpty()) {
            fieldErrors.put("fullName", "fullName không được để trống");
        } else if (fullName.length() > 100) {
            fieldErrors.put("fullName", "fullName tối đa 100 ký tự");
        }

        String email = request.email() != null ? request.email().trim() : null;
        if (email == null || email.isEmpty()) {
            fieldErrors.put("email", "email không được để trống");
        } else if (email.length() > 150) {
            fieldErrors.put("email", "email tối đa 150 ký tự");
        }

        String phone = request.phone() != null ? request.phone().trim() : null;
        if (phone != null && !phone.isEmpty() && !phone.matches(PHONE_REGEX)) {
            fieldErrors.put("phone", "phone phải gồm đúng 10 chữ số và bắt đầu bằng 0");
        } else if (phone != null && phone.isEmpty()) {
            phone = null;
        }

        String memberLevel = request.memberLevel();
        if (memberLevel == null || memberLevel.isBlank()) {
            memberLevel = "STANDARD";
        } else {
            memberLevel = memberLevel.trim();
            if (!ALLOWED_MEMBER_LEVELS.contains(memberLevel)) {
                fieldErrors.put("memberLevel", "memberLevel chỉ nhận STANDARD hoặc GOLD");
            }
        }

        if (!fieldErrors.isEmpty()) {
            throw new IllegalArgumentException(fieldErrors.toString());
        }

        if (customerRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email đã tồn tại trong hệ thống");
        }

        Customer customer = new Customer();
        customer.setFullName(fullName);
        customer.setEmail(email);
        customer.setPhone(phone);
        customer.setMemberLevel(memberLevel);

        Customer saved = customerRepository.save(customer);
        return CustomerResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomerById(Long id) {
        Customer customer = customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng với id: " + id));
        return CustomerResponse.from(customer);
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerResponse> getCustomers(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page phải >= 0");
        }
        if (size < 1 || size > 50) {
            throw new IllegalArgumentException("size phải nằm trong khoảng từ 1 đến 50");
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by("id").ascending());
        Page<Customer> customerPage = customerRepository.findAll(pageable);

        List<CustomerResponse> content = customerPage.getContent().stream()
                .map(CustomerResponse::from)
                .toList();

        return new PageResponse<>(
                content,
                customerPage.getNumber(),
                customerPage.getSize(),
                customerPage.getTotalElements(),
                customerPage.getTotalPages()
        );
    }
}
