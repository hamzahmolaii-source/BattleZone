extends Node3D

const ARENA := 30.0
const PLAYER_SPEED := 8.0
const ENEMY_SPEED := 3.5
const FIRE_RANGE := 12.0
const STICK_RADIUS := 110.0

var player: Node3D
var camera: Camera3D
var enemies: Array[Node3D] = []
var health := 100.0
var score := 0
var spawn_timer := 0.0
var fire_timer := 0.0
var game_over := false

var touch_id := -1
var stick_origin := Vector2.ZERO
var stick := Vector2.ZERO

var label: Label
var base: Panel
var knob: Panel

func _ready() -> void:
	_build_world()
	_build_ui()

func _material(color: Color) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.albedo_color = color
	return m

func _box(size: Vector3, color: Color, pos: Vector3, parent: Node) -> MeshInstance3D:
	var node := MeshInstance3D.new()
	var mesh := BoxMesh.new()
	mesh.size = size
	mesh.material = _material(color)
	node.mesh = mesh
	node.position = pos
	parent.add_child(node)
	return node

func _character(color: Color) -> Node3D:
	var root := Node3D.new()
	_box(Vector3(0.8, 1.0, 0.5), color, Vector3(0, 1.1, 0), root)
	_box(Vector3(0.5, 0.5, 0.5), Color(0.95, 0.8, 0.65), Vector3(0, 1.9, 0), root)
	_box(Vector3(0.25, 0.6, 0.3), color.darkened(0.4), Vector3(-0.22, 0.3, 0), root)
	_box(Vector3(0.25, 0.6, 0.3), color.darkened(0.4), Vector3(0.22, 0.3, 0), root)
	_box(Vector3(0.15, 0.15, 0.9), Color(0.15, 0.15, 0.15), Vector3(0.45, 1.2, -0.4), root)
	add_child(root)
	return root

func _build_world() -> void:
	var env := Environment.new()
	env.background_mode = Environment.BG_COLOR
	env.background_color = Color(0.55, 0.75, 0.95)
	env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	env.ambient_light_color = Color(0.6, 0.6, 0.65)
	var world := WorldEnvironment.new()
	world.environment = env
	add_child(world)

	var sun := DirectionalLight3D.new()
	sun.rotation_degrees = Vector3(-55, 30, 0)
	add_child(sun)

	_box(Vector3(ARENA * 2, 1, ARENA * 2), Color(0.35, 0.6, 0.3), Vector3(0, -0.5, 0), self)
	var rng := RandomNumberGenerator.new()
	rng.seed = 7
	for i in 40:
		var p := Vector3(rng.randf_range(-ARENA, ARENA), 0, rng.randf_range(-ARENA, ARENA))
		if p.length() < 5.0:
			continue
		_box(Vector3(0.5, 2, 0.5), Color(0.4, 0.25, 0.15), p + Vector3(0, 1, 0), self)
		_box(Vector3(2, 2, 2), Color(0.15, 0.45, 0.2), p + Vector3(0, 2.8, 0), self)

	player = _character(Color(0.2, 0.4, 0.9))
	camera = Camera3D.new()
	add_child(camera)
	camera.position = Vector3(0, 14, 11)
	camera.look_at(Vector3.ZERO)

func _circle(diameter: float, color: Color, parent: Node) -> Panel:
	var p := Panel.new()
	var style := StyleBoxFlat.new()
	style.bg_color = color
	style.set_corner_radius_all(int(diameter / 2))
	p.add_theme_stylebox_override("panel", style)
	p.size = Vector2(diameter, diameter)
	p.mouse_filter = Control.MOUSE_FILTER_IGNORE
	p.visible = false
	parent.add_child(p)
	return p

func _build_ui() -> void:
	var layer := CanvasLayer.new()
	add_child(layer)
	label = Label.new()
	label.position = Vector2(30, 20)
	label.add_theme_font_size_override("font_size", 36)
	layer.add_child(label)
	base = _circle(STICK_RADIUS * 2, Color(1, 1, 1, 0.25), layer)
	knob = _circle(90, Color(1, 1, 1, 0.7), layer)

func _unhandled_input(event: InputEvent) -> void:
	if event is InputEventScreenTouch:
		if event.pressed:
			if game_over:
				get_tree().reload_current_scene()
			elif touch_id == -1:
				touch_id = event.index
				stick_origin = event.position
				base.position = stick_origin - base.size / 2
				knob.position = stick_origin - knob.size / 2
				base.visible = true
				knob.visible = true
		elif event.index == touch_id:
			_release_stick()
	elif event is InputEventScreenDrag and event.index == touch_id:
		var offset: Vector2 = (event.position - stick_origin).limit_length(STICK_RADIUS)
		stick = offset / STICK_RADIUS
		knob.position = stick_origin + offset - knob.size / 2

func _release_stick() -> void:
	touch_id = -1
	stick = Vector2.ZERO
	base.visible = false
	knob.visible = false

func _process(delta: float) -> void:
	if game_over:
		return
	var move := Vector3(stick.x, 0, stick.y)
	player.position += move * PLAYER_SPEED * delta
	player.position.x = clampf(player.position.x, -ARENA, ARENA)
	player.position.z = clampf(player.position.z, -ARENA, ARENA)
	if move.length() > 0.1:
		player.rotation.y = atan2(-move.x, -move.z)
	camera.position = player.position + Vector3(0, 14, 11)

	spawn_timer -= delta
	if spawn_timer <= 0.0 and enemies.size() < 15:
		spawn_timer = maxf(0.5, 2.0 - score * 0.04)
		var enemy := _character(Color(0.85, 0.2, 0.2))
		var angle := randf() * TAU
		enemy.position = player.position + Vector3(cos(angle), 0, sin(angle)) * 18.0
		enemies.append(enemy)

	var nearest: Node3D = null
	var nearest_distance := FIRE_RANGE
	for enemy in enemies:
		var to_player := player.position - enemy.position
		var distance := to_player.length()
		if distance > 1.2:
			enemy.position += to_player.normalized() * ENEMY_SPEED * delta
			enemy.rotation.y = atan2(-to_player.x, -to_player.z)
		else:
			health -= 15.0 * delta
		if distance < nearest_distance:
			nearest = enemy
			nearest_distance = distance

	fire_timer -= delta
	if nearest and fire_timer <= 0.0:
		fire_timer = 0.45
		_shoot(nearest)

	if health <= 0.0:
		health = 0.0
		game_over = true
		_release_stick()
		label.text = "باختی! امتیاز: %d\nبرای شروع دوباره لمس کن" % score
	else:
		label.text = "جان: %d    امتیاز: %d" % [ceili(health), score]

func _shoot(target: Node3D) -> void:
	var from := player.position + Vector3(0, 1.2, 0)
	var to := target.position + Vector3(0, 1.2, 0)
	var bullet := _box(Vector3(0.25, 0.25, 0.25), Color(1, 0.85, 0.1), from, self)
	var tween := create_tween()
	tween.tween_property(bullet, "position", to, 0.1)
	tween.tween_callback(bullet.queue_free)
	enemies.erase(target)
	target.queue_free()
	score += 1
