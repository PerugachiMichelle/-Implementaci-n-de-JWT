package ec.edu.espe.usuarios.services.impl;
import ec.edu.espe.usuarios.dto.request.UserCreateRequest;
import ec.edu.espe.usuarios.dto.response.AuthResponse;
import ec.edu.espe.usuarios.dto.response.PersonResponse;
import ec.edu.espe.usuarios.dto.response.RoleResponse;
import ec.edu.espe.usuarios.dto.response.UserResponse;
import ec.edu.espe.usuarios.entity.Person;
import ec.edu.espe.usuarios.entity.Role;
import ec.edu.espe.usuarios.entity.User;
import ec.edu.espe.usuarios.entity.UserRole;
import ec.edu.espe.usuarios.entity.UserRoleId;
import ec.edu.espe.usuarios.repository.PersonRepository;
import ec.edu.espe.usuarios.repository.RoleRepository;
import ec.edu.espe.usuarios.repository.UserRepository;
import ec.edu.espe.usuarios.repository.UserRoleRepository;
import ec.edu.espe.usuarios.security.JwtUtil;
import ec.edu.espe.usuarios.services.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;


import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor

public class UserServiceImpl implements UserService {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PersonRepository personRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    private final JwtUtil jwtUtil;
    private final PasswordEncoder passwordEncoder;

    @Override
    public UserResponse createUser(UserCreateRequest userRequest){
        //validaciones de unicidad
        if (personRepository.existsByEmail(userRequest.getEmail()))
            throw new IllegalArgumentException("El correo ya esta registrado");
        if (personRepository.existsByDni(userRequest.getDni()))
            throw new IllegalArgumentException("El DNI ya esta registrado");


        Person person = Person.builder()
                .dni(userRequest.getDni())
                .firstName(userRequest.getFirstName())
                .middleName(userRequest.getMiddleName())
                .lastName(userRequest.getLastName())
                .email(userRequest.getEmail())
                .phone(userRequest.getPhone())
                .address(userRequest.getAddress())
                .nationality(userRequest.getNationality())
                .build();

        person = personRepository.save(person);

        //capturar el id de la persona
        //generar el username

        User user = User.builder()
                .id(person.getId())
                .person(person)
                .username(generateUsername(userRequest.getFirstName(), userRequest.getMiddleName(), userRequest.getLastName()))
                .passwordHash(userRequest.getDni())
                .build();
        //buscar un algoritmo en algun repositorio que cifre mi passwordHash

        user = userRepository.save(user);
        return mapToUserResponse(user);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserResponse> getUsers() {
        //stream example: get all users and convert to UserResponse
        return userRepository.findAll().stream()
                .map(user -> mapToUserResponse(user))
                //this::mapToUserResponse (otra forma de hacerlo)
                .collect(Collectors.toList());

    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUserById(UUID id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado con id: " + id));
        return mapToUserResponse(user);
    }

    @Override
    @Transactional(readOnly = true)
    public UserResponse getUserByDni(String dni) {
        User user = userRepository.findByPersonDni(dni)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado con DNI: " + dni));
        return mapToUserResponse(user);
    }

    @Override
    @Transactional
    public UserResponse assigneRole(UUID userId, UUID roleId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));

        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rol no encontrado"));

        if (userRoleRepository.existsByUserIdAndRoleId(userId, roleId))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El rol ya esta asignado al usuario");

        UserRoleId userRoleId = new UserRoleId(userId, roleId);

        UserRole userRole = UserRole.builder()
                .id(userRoleId)
                .user(user)
                .role(role)
                .build();

        userRoleRepository.save(userRole);

        return mapToUserResponse(user);
    }

    private String generateUsername(String firstName, String middleName, String lastName) {
        StringBuilder username = new StringBuilder();
        if (firstName != null && !firstName.isBlank()) username.append(firstName.substring(0, 1).toLowerCase());
        if (middleName != null && !middleName.isBlank()) username.append(middleName.substring(0, 1).toLowerCase());
        if (lastName != null && !lastName.isBlank()) username.append(lastName.toLowerCase());
        return username.toString();
    }

    private UserResponse mapToUserResponse(User user) {
        Person person = user.getPerson();
        PersonResponse personResponse = PersonResponse.builder()
                .id(person.getId())
                .dni(person.getDni())
                .firstName(person.getFirstName())
                .middleName(person.getMiddleName())
                .lastName(person.getLastName())
                .email(person.getEmail())
                .phone(person.getPhone())
                .address(person.getAddress())
                .nationality(person.getNationality())
                .build();

        List<RoleResponse> roles = userRoleRepository.findByUserId(user.getId()).stream()
                .map(userRole -> {
                    Role role = userRole.getRole();
                    return RoleResponse.builder()
                            .id(role.getId())
                            .name(role.getName())
                            .description(role.getDescription())
                            .active(role.getActive())
                            .createdAt(role.getCreatedAt())
                            .updatedAt(role.getUpdatedAt())
                            .build();
                })
                .collect(Collectors.toList());

        return UserResponse.builder()
                .id(user.getId())
                .username(user.getUsername())
                .lastLogin(user.getLastLogin())
                .person(personResponse)
                .roles(roles)
                .build();
    }

    @Override
    public AuthResponse login(String username, String password) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado"));

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new RuntimeException("Contraseña incorrecta");
        }

        String token = jwtUtil.generateToken(username);
        return AuthResponse.builder()
                .accessToken(token)
                .username(username)
                .message("Login exitoso")
                .build();
    }

    @Override
    public AuthResponse registro(String username, String password, String dni) {
        if (userRepository.findByUsername(username).isPresent()) {
            throw new RuntimeException("Usuario ya existe");
        }

        Person person = Person.builder().dni(dni).build();
        personRepository.save(person);

        User user = User.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(password))
                .person(person)
                .build();
        userRepository.save(user);

        String token = jwtUtil.generateToken(username);
        return AuthResponse.builder()
                .accessToken(token)
                .username(username)
                .message("Registro exitoso")
                .build();
    }


}