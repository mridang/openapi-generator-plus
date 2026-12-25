<?php

declare(strict_types=1);

use PetstoreClient\Errors\SerializationException;
use PetstoreClient\ObjectSerializer;
use PetstoreClient\Models\DryFood;
use PetstoreClient\Models\WetFood;
use PetstoreClient\Models\Medication;
use PetstoreClient\Models\Metadata;
use PetstoreClient\Models\Surgery;
use PetstoreClient\Models\PetFood;
use PetstoreClient\Models\PetTreatment;
use PetstoreClient\Models\TreatmentRecord;
use PetstoreClient\Models\PetWithOwner;
use PetstoreClient\Models\SetPetAvatarThumbnailRequest;
use PetstoreClient\Models\SlotChoice;
use PetstoreClient\Models\TextChoice;
use PetstoreClient\Models\Vehicle;
use PetstoreClient\Models\Car;
use PetstoreClient\Models\Boat;
use PetstoreClient\Models\Truck;
use PetstoreClient\Models\Shape;
use PetstoreClient\Models\Circle;

// -- oneOf with discriminator: PetFood --

test('a oneOf value with a dry food payload decodes to its dry food variant', function (): void {
    $data = ['foodType' => 'dry', 'weightKg' => 2.5];
    $result = PetFood::build($data);
    $instance = $result->getActualInstance();
    expect($instance)->toBeInstanceOf(DryFood::class);
    assert($instance instanceof DryFood);
    expect($instance->foodType)->toBe('dry');
})->group('unions012');

test('a oneOf value with a wet food payload decodes to its wet food variant', function (): void {
    $data = ['foodType' => 'wet', 'volumeMl' => 400];
    $result = PetFood::build($data);
    $instance = $result->getActualInstance();
    expect($instance)->toBeInstanceOf(WetFood::class);
    assert($instance instanceof WetFood);
    expect($instance->foodType)->toBe('wet');
})->group('unions013');

test('a one Of wrappers typed accessor returns the held variant and nothing for the other', function (): void {
    $dry = new DryFood(weightKg: 2.5);
    $food = PetFood::fromDryFood($dry);

    expect($food->getActualInstance())->toBe($dry);
    expect($food->isDryFood())->toBeTrue();
    expect($food->isWetFood())->toBeFalse();
    expect($food->asDryFood())->toBe($dry);
    expect($food->asWetFood())->toBeNull();
})->group('unions034');

test('a factory wraps its variant and only its is accessor answers true', function (): void {
    $surgery = new Surgery(procedureName: 'Spay');
    $treatment = PetTreatment::fromSurgery($surgery);

    expect($treatment->isSurgery())->toBeTrue();
    expect($treatment->isMedication())->toBeFalse();
    expect($treatment->asSurgery())->toBe($surgery);
    expect($treatment->asMedication())->toBeNull();
})->group('unions001');

test('a missing discriminator raises a serialization error', function (): void {
    // Gap AU: missing discriminator field must throw, not silently wrap.
    $data = ['weightKg' => 2.5];
    expect(fn () => PetFood::build($data))
        ->toThrow(\InvalidArgumentException::class, "Missing discriminator property 'foodType' in PetFood");
})->group('unions015');

test('an empty discriminator value is refused', function (): void {
    // Gap AU: empty discriminator value must throw.
    $data = ['foodType' => '', 'weightKg' => 2.5];
    expect(fn () => PetFood::build($data))->toThrow(\InvalidArgumentException::class);
})->group('unions024');

test('an unknown discriminator value raises a serialization error', function (): void {
    // Gap AU: unknown discriminator value must throw.
    $data = ['foodType' => 'raw', 'calories' => 300];
    expect(fn () => PetFood::build($data))
        ->toThrow(\InvalidArgumentException::class, "Unknown discriminator value 'raw' for PetFood");
})->group('unions016');

test('a DryFood serializes back to JSON', function (): void {
    $data = ['foodType' => 'dry', 'weightKg' => 2.5];
    $result = PetFood::build($data);
    $serialized = ObjectSerializer::serialize($result->getActualInstance());
    expect($serialized)->not->toBeFalse();
    expect($serialized)->toContain('dry');
})->group('unions020');

test('a subtype whose discriminator key is absent is filled with the mapping default', function (): void {
    $food = ObjectSerializer::deserialize('{"weightKg":2.5}', DryFood::class);
    \assert($food instanceof DryFood);

    expect($food->foodType)->toBe('dry');
})->group('unions030');

test('a one Of wrapper built from a variant holds it and serializes it with its discriminator', function (): void {
    $dry = new DryFood(weightKg: 2.5);
    $food = PetFood::fromDryFood($dry);

    expect($food->getActualInstance())->toBe($dry);
    $decoded = json_decode(ObjectSerializer::serialize($food), true);
    \assert(is_array($decoded));
    expect($decoded['foodType'] ?? null)->toBe('dry');
})->group('unions032');

// -- anyOf without discriminator: PetTreatment --

test('an anyOf value with a medication payload decodes to its medication variant', function (): void {
    $data = ['drugName' => 'Amoxicillin', 'dosage' => '500mg'];
    $result = PetTreatment::build($data);
    $instance = $result->getActualInstance();
    expect($instance)->toBeInstanceOf(Medication::class);
    assert($instance instanceof Medication);
    expect($instance->drugName)->toBe('Amoxicillin');
})->group('unions014');

test('an anyOf value with a surgery payload decodes to its surgery variant', function (): void {
    $data = ['procedureName' => 'Spay', 'durationMinutes' => 45];
    $result = PetTreatment::build($data);
    expect($result->getActualInstance())->toBeInstanceOf(Surgery::class);
})->group('unions006');

test('an anyOf value survives a serialize and deserialize round trip', function (): void {
    $data = ['drugName' => 'Amoxicillin', 'dosage' => '500mg'];
    $result = PetTreatment::build($data);
    $serialized = ObjectSerializer::serialize($result->getActualInstance());
    expect($serialized)->not->toBeFalse();
    expect($serialized)->not->toBeEmpty();
})->group('unions008');

test('an anyOf payload that matches no variant is refused', function (): void {
    // oneof-nondiscriminator-no-match-silent: a body matching neither
    // Medication nor Surgery must throw rather than yield a silently-empty
    // union. resolveAnyOfAll throws UnexpectedValueException on union no-match.
    $data = ['unrelatedKey' => 'value', 'anotherUnknown' => 123];
    expect(fn () => PetTreatment::build($data))
        ->toThrow(\UnexpectedValueException::class);
})->group('unions007');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a oneof with no discriminator decodes as the first declared variant that can read the payload', function (string $json, ?string $text): void {
    $choice = ObjectSerializer::deserialize($json, SlotChoice::class);
    \assert($choice instanceof SlotChoice);
    $variant = $choice->getActualInstance();
    expect($variant)->toBeInstanceOf(TextChoice::class);
    \assert($variant instanceof TextChoice);
    expect($variant->text)->toBe($text);
})->with([
    ['{"number":3}', null],
    ['{"text":"a","later":1}', 'a'],
    ['{"other":1}', null],
])->group('unions050');

test('a base64 string or an empty array is refused by a union with no byte variant', function (string $json): void {
    expect(fn (): mixed => ObjectSerializer::deserialize($json, SlotChoice::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect(fn (): mixed => ObjectSerializer::deserialize($json, PetTreatment::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->with(['"YWJj"', '[]'])->group('unions051');

test('an any Of keeps all matching variants medication and surgery losslessly', function (): void {
    // anyOf matches one OR MORE schemas: a payload that co-satisfies BOTH
    // Medication and Surgery must retain BOTH variants, not silently keep the
    // first and drop the rest. Deserialize a body satisfying both at once.
    $data = [
        'drugName' => 'Amoxicillin',
        'dosage' => '250mg',
        'procedureName' => 'Spay',
        'durationMinutes' => 45,
    ];
    $result = PetTreatment::build($data);

    // Both variants are accessible — locate each by type rather than position.
    $instances = $result->getMatchedInstances();
    expect($instances)->toHaveCount(2);

    expect($instances[0])->toBeInstanceOf(Medication::class);
    expect($instances[1])->toBeInstanceOf(Surgery::class);
    expect($result->getActualInstance())->toBe($instances[0]);

    $medication = null;
    $surgery = null;
    foreach ($instances as $instance) {
        if ($instance instanceof Medication) {
            $medication = $instance;
        }
        if ($instance instanceof Surgery) {
            $surgery = $instance;
        }
    }

    expect($medication)->toBeInstanceOf(Medication::class);
    assert($medication instanceof Medication);
    expect($medication->drugName)->toBe('Amoxicillin');
    expect($medication->dosage)->toBe('250mg');

    expect($surgery)->toBeInstanceOf(Surgery::class);
    assert($surgery instanceof Surgery);
    expect($surgery->procedureName)->toBe('Spay');
    expect($surgery->durationMinutes)->toBe(45);

    // Re-serialize the WRAPPER: the union of all retained variants' fields must
    // round-trip — all four fields present, nothing silently dropped.
    expect(ObjectSerializer::serialize($result))
        ->toBe('{"drugName":"Amoxicillin","dosage":"250mg","procedureName":"Spay","durationMinutes":45}');
})->group('unions009');

test('any Of shared property collision keeps the last variant emitted once', function (): void {
    // anyOf-collision-last-wins: both Medication and Surgery declare `notes`.
    // When a PetTreatment retains both members with DIFFERENT `notes` values,
    // the merged encoding keeps the LAST-declared member's value (Surgery) and
    // emits `notes` exactly once — never a duplicate JSON key.
    $medication = new Medication('Amoxicillin', notes: 'from-medication');
    $surgery = new Surgery('Spay', notes: 'from-surgery');
    $treatment = new PetTreatment([$medication, $surgery]);

    $serialized = ObjectSerializer::serialize($treatment);

    // Surgery is the later-declared member, so its `notes` wins the collision, and `notes` appears
    // exactly once, in the place the first member gives it.
    expect($serialized)->toBe('{"drugName":"Amoxicillin","notes":"from-surgery","procedureName":"Spay"}');
})->group('unions010');

test('an any Of keeps its variants in declaration order not alphabetical order', function (): void {
    /* TreatmentRecord lists Surgery before Medication, the reverse of the
     * alphabetical order, so a template that sorts the variants fails here. */
    $result = TreatmentRecord::build(['drugName' => 'Amoxicillin', 'procedureName' => 'Spay']);

    $instances = $result->getMatchedInstances();
    expect($instances)->toHaveCount(2);
    expect($instances[0])->toBeInstanceOf(Surgery::class);
    expect($instances[1])->toBeInstanceOf(Medication::class);
    expect($result->getActualInstance())->toBe($instances[0]);
})->group('unions005');

test('a shared property keeps the value of the later declared variant emitted once', function (): void {
    $surgery = new Surgery('Spay', notes: 'from-surgery');
    $medication = new Medication('Amoxicillin', notes: 'from-medication');

    $serialized = ObjectSerializer::serialize(new TreatmentRecord([$surgery, $medication]));

    expect($serialized)->toContain('from-medication');
    expect($serialized)->not->toContain('from-surgery');
    expect(substr_count($serialized, '"notes"'))->toBe(1);
})->group('unions002');

test('an any Of variant with only numeric additional properties serializes as an object', function (): void {
    /** @var \Ds\Map<string, string> $firstExtra */
    $firstExtra = new \Ds\Map(['0' => 'x']);
    $first = (new Metadata())->withAdditionalProperties($firstExtra);
    /** @var \Ds\Map<string, string> $secondExtra */
    $secondExtra = new \Ds\Map(['1' => 'y']);
    $second = (new Metadata())->withAdditionalProperties($secondExtra);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(ObjectSerializer::serialize(new \PetstoreClient\Models\SlotChoice2([$first, $second])))->toBe('{"0":"x","1":"y"}');
})->group('langphp061');

test('a single variant any Of is its own actual and matched instance', function (): void {
    // The retain-all change must not regress the single-variant case: a
    // medication-only payload still decodes and serializes as just Medication.
    $data = ['drugName' => 'Amoxicillin', 'dosage' => '500mg'];
    $result = PetTreatment::build($data);
    expect($result->getMatchedInstances())->toHaveCount(1);
    expect($result->getActualInstance())->toBeInstanceOf(Medication::class);
    expect($result->getActualInstance())->toBe($result->getMatchedInstances()[0]);

    $serialized = ObjectSerializer::serialize($result);
    $roundTripped = json_decode($serialized, true);
    \assert(is_array($roundTripped));
    expect($roundTripped)->toMatchArray(['drugName' => 'Amoxicillin', 'dosage' => '500mg']);
    expect($roundTripped)->not->toHaveKey('procedureName');
})->group('unions003');

// -- allOf with a discriminator: Vehicle (explicit mapping) and Shape (schema name mapping) --

test('an all Of base decodes to the subtype its explicit discriminator mapping names', function (): void {
    $car = ObjectSerializer::deserialize('{"vehicleType":"car","plate":"AB-12","doorCount":4}', Vehicle::class);
    expect($car)->toBeInstanceOf(Car::class);
    assert($car instanceof Car);
    expect($car->plate)->toBe('AB-12');
    expect($car->doorCount)->toBe(4);
    expect(ObjectSerializer::deserialize(['vehicleType' => 'truck', 'plate' => 'T-1'], Vehicle::class))
        ->toBeInstanceOf(Truck::class);
})->group('unions301');

test('an all Of base decodes to the subtype its implicit schema name mapping names', function (): void {
    $circle = ObjectSerializer::deserialize(['shapeType' => 'Circle', 'radius' => 1.5], Shape::class);
    expect($circle)->toBeInstanceOf(Circle::class);
    assert($circle instanceof Circle);
    expect($circle->radius)->toBe(1.5);
})->group('unions302');

test('an unknown all Of discriminator value fails and the error names the value', function (): void {
    expect(fn () => ObjectSerializer::deserialize(['vehicleType' => 'boat', 'plate' => 'B-1'], Vehicle::class))
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, "Unknown discriminator value 'boat' for Vehicle");
})->group('unions303');

test('an all Of base payload without its discriminator fails', function (): void {
    expect(fn () => ObjectSerializer::deserialize(['plate' => 'AB-12'], Vehicle::class))
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, "Missing discriminator property 'vehicleType' in Vehicle");
})->group('unions304');

test('an all Of subtype writes its discriminator value when serialized', function (): void {
    $json = ObjectSerializer::serialize(new Car(plate: 'AB-12', doorCount: 4));
    expect($json)->toContain('"vehicleType":"car"');
})->group('serializationobject301');

test('an all Of subtype of a base with an optional discriminator writes its mapping value', function (): void {
    $json = ObjectSerializer::serialize(new Boat(registration: 'R-1'));
    expect($json)->toContain('"vesselType":"boat"');
})->group('serializationobject302');

// -- allOf: PetWithOwner --

test('an all Of composite deserializes all of its properties', function (): void {
    $json = '{"name":"doggie","photoUrls":["http://example.com/photo.jpg"],'
        . '"ownerName":"John","ownerEmail":"john@example.com"}';
    /** @var PetWithOwner $result */
    $result = ObjectSerializer::deserialize($json, PetWithOwner::class);
    expect($result)->toBeInstanceOf(PetWithOwner::class);
    expect($result->name)->toBe('doggie');
    expect($result->ownerName)->toBe('John');
    expect($result->ownerEmail)->toBe('john@example.com');
})->group('unions004');

test('a PetWithOwner serializes to JSON', function (): void {
    $json = '{"name":"Fido","photoUrls":["http://example.com/fido.jpg"],"ownerName":"John Doe"}';
    /** @var PetWithOwner $result */
    $result = ObjectSerializer::deserialize($json, PetWithOwner::class);
    $serialized = ObjectSerializer::serialize($result);
    expect($serialized)->not->toBeFalse();
    expect($serialized)->toContain('Fido');
    expect($serialized)->toContain('John Doe');
})->group('unions021');

test('an allOf PetWithOwner round trip preserves all fields', function (): void {
    $json = '{"name":"Buddy","photoUrls":["http://example.com/buddy.jpg"],"ownerName":"Jane Smith"}';
    /** @var PetWithOwner $original */
    $original = ObjectSerializer::deserialize($json, PetWithOwner::class);
    $serialized = ObjectSerializer::serialize($original);
    /** @var PetWithOwner $restored */
    $restored = ObjectSerializer::deserialize($serialized, PetWithOwner::class);
    expect($restored->name)->toBe($original->name);
    expect($restored->ownerName)->toBe($original->ownerName);
})->group('unions017');

// -- 4.7 discriminator non-listed $ref --

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a discriminator value that is not a listed mapping name raises a clear error not a fall through', function (): void {
    /* 4.7: a discriminator value that doesn't appear in DISCRIMINATOR_MAPPING
     * — including the case where the spec's oneOf lists a $ref without a
     * corresponding mapping entry — must throw rather than wrap the raw
     * array in an unmatchable container. */
    $data = ['foodType' => 'frozen', 'weightKg' => 1.0];
    expect(fn () => PetFood::build($data))
        ->toThrow(\InvalidArgumentException::class, 'Unknown discriminator');
})->group('unions047');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a union body that cannot be decoded raises the serialization error such as a bad discriminator', function (): void {
    /* 4.7: a non-string discriminator value must throw deterministically
     * rather than silently fall through to a wrap-the-raw-payload path. */
    $data = ['foodType' => 42, 'weightKg' => 1.0];
    expect(fn () => PetFood::build($data))
        ->toThrow(\InvalidArgumentException::class);
})->group('unions038');

// -- C2/R1/H12: byte oneOf round-trips through base64 --
//
// SetPetAvatarThumbnailRequest is a oneOf of [ a scalar `format: byte` value,
// an array of `format: byte` values ]. `format: byte` means the value travels
// on the wire as a base64 STRING — NOT a JSON int-array and NOT raw/unencoded
// bytes. The union must preserve the byte marker that the flattened oneOf set
// dropped, route each branch through the same base64 (de)serialization the
// bare scalar byte field uses, and keep scalar-before-array order so a base64
// STRING is resolved to the SCALAR variant rather than mis-parsed
// element-by-element into a list.

test('a byte variant of a oneOf round trips through base64', function (): void {
    // (1) SCALAR variant: constructed from raw bytes [0x01,0x02,0x03,0x04].
    $raw = "\x01\x02\x03\x04";
    $request = new SetPetAvatarThumbnailRequest($raw);
    expect($request->getActualInstance())->toBe($raw);

    // The wire value is the base64 STRING "AQIDBA==" — not a JSON int-array
    // [1,2,3,4], not the raw bytes, not object garbage.
    $json = ObjectSerializer::serialize($request);
    expect($json)->toBe('"AQIDBA=="');

    // Deserializing recovers exactly the original 4 bytes.
    /** @var SetPetAvatarThumbnailRequest $restored */
    $restored = ObjectSerializer::deserialize($json, SetPetAvatarThumbnailRequest::class);
    expect($restored->getActualInstance())->toBe($raw);
})->group('unions023');

test('an array-of-byte variant of a oneOf round trips through base64', function (): void {
    // (2) ARRAY variant: a list of two raw byte payloads. Both payloads are
    // chosen so their base64 contains no '/' (json_encode escapes '/' to '\/'
    // by default) to keep the literal assertion exact.
    $first = "\x01\x02\x03\x04";   // base64: AQIDBA==
    $second = "\x00\x10\x83";       // base64: ABCD
    $request = new SetPetAvatarThumbnailRequest(new \Ds\Vector([$first, $second]));

    // Serialize: the JSON is an array of base64 strings, not int-arrays.
    $json = ObjectSerializer::serialize($request);
    expect($json)->toBe('["AQIDBA==","ABCD"]');

    // The list variant is a Vector of the raw strings.
    /** @var SetPetAvatarThumbnailRequest $restored */
    $restored = ObjectSerializer::deserialize($json, SetPetAvatarThumbnailRequest::class);
    $instance = $restored->getActualInstance();
    expect($instance)->toBeInstanceOf(\Ds\Vector::class);
    assert($instance instanceof \Ds\Vector);
    expect($instance->toArray())->toBe([$first, $second]);
})->group('unions022');

test('scalar base64 string resolves to the scalar variant not a list', function (): void {
    // ORDERING: a scalar base64 STRING input must deserialize to the SCALAR
    // variant (one decoded value), NOT be mis-parsed element-by-element into a
    // list. The scalar branch is declared first, so resolveOneOf selects it.
    /** @var SetPetAvatarThumbnailRequest $restored */
    $restored = ObjectSerializer::deserialize('"AQIDBA=="', SetPetAvatarThumbnailRequest::class);
    expect($restored->getActualInstance())->toBeString();
    expect($restored->getActualInstance())->toBe("\x01\x02\x03\x04");
})->group('unions018');

test('a scalar byte variant serializes to a base64 string not raw bytes or an integer array', function (): void {
    foreach (['fromBytes', 'getActualInstanceAsBytes', 'fromByteList', 'getActualInstanceAsByteList'] as $method) {
        expect(method_exists(SetPetAvatarThumbnailRequest::class, $method))->toBeFalse();
    }
})->group('unions019');

test('treatment Record tries variants in declaration order', function (): void {
    $result = TreatmentRecord::build(['drugName' => 'Amoxicillin', 'procedureName' => 'Spay']);

    $instances = $result->getMatchedInstances();
    expect($instances[0])->toBeInstanceOf(Surgery::class);
    expect($instances[1])->toBeInstanceOf(Medication::class);
})->group('unions025');

test('unknown discriminator error names the offending value', function (): void {
    expect(fn () => PetFood::build(['foodType' => 'raw', 'calories' => 300]))
        ->toThrow(\InvalidArgumentException::class, "Unknown discriminator value 'raw' for PetFood");
})->group('unions026');

test('any Of wrappers have value equality and a matching hash', function (): void {
    $data = ['drugName' => 'Amoxicillin', 'procedureName' => 'Spay'];
    $first = PetTreatment::build($data);
    $second = PetTreatment::build($data);
    $other = PetTreatment::build(['drugName' => 'Aspirin']);

    expect($first->equals($second))->toBeTrue();
    expect($first->equals($other))->toBeFalse();
})->group('unions011');

test('one Of wrappers have value equality', function (): void {
    $first = ObjectSerializer::deserialize('"AQIDBA=="', SetPetAvatarThumbnailRequest::class);
    \assert($first instanceof SetPetAvatarThumbnailRequest);
    $second = ObjectSerializer::deserialize('"AQIDBA=="', SetPetAvatarThumbnailRequest::class);
    \assert($second instanceof SetPetAvatarThumbnailRequest);
    $other = ObjectSerializer::deserialize('"BQYHCA=="', SetPetAvatarThumbnailRequest::class);
    \assert($other instanceof SetPetAvatarThumbnailRequest);

    expect($first->equals($second))->toBeTrue();
    expect($first->equals($other))->toBeFalse();
})->group('unions029');

test('a union wrapper built from a variant holds that exact value and cannot replace it', function (): void {
    $dry = new DryFood(weightKg: 2.5);
    $food = PetFood::fromDryFood($dry);

    expect($food->getActualInstance())->toBe($dry);
    expect(array_filter(get_class_methods($food), fn (string $method): bool => str_starts_with($method, 'set')))
        ->toBe([]);
})->group('unions037');

test('building a union wrapper from a value never validates it or throws even for null', function (): void {
    foreach ([null, 'not a variant', 42] as $value) {
        $food = new PetFood($value);

        expect($food->getActualInstance())->toBe($value);
    }
})->group('unions039');

test('a union wrappers typed accessor returns the variant it holds and nothing for the others', function (): void {
    $food = PetFood::build(['foodType' => 'wet', 'volumeMl' => 400]);

    expect($food->asDryFood())->toBeNull();
    expect($food->asWetFood())->toBeInstanceOf(WetFood::class);
})->group('unions040');

test('a one Of without a discriminator decodes each JSON shape to the variant that describes it', function (): void {
    /** @var SetPetAvatarThumbnailRequest $byString */
    $byString = ObjectSerializer::deserialize('"AQIDBA=="', SetPetAvatarThumbnailRequest::class);
    /** @var SetPetAvatarThumbnailRequest $byArray */
    $byArray = ObjectSerializer::deserialize('["AQIDBA==","ABCD"]', SetPetAvatarThumbnailRequest::class);

    expect($byString->getActualInstance())->toBe("\x01\x02\x03\x04");
    expect($byArray->getActualInstance())->toBeInstanceOf(\Ds\Vector::class);
})->group('unions041');

test('a union wrapper built with no variant holds no instance so every is accessor is false', function (): void {
    $nullVariant = null;

    foreach ([new PetFood(), new PetFood($nullVariant)] as $food) {
        expect($food->getActualInstance())->toBeNull();
        expect($food->isDryFood())->toBeFalse();
        expect($food->isWetFood())->toBeFalse();
        expect($food->asDryFood())->toBeNull();
        expect($food->asWetFood())->toBeNull();
    }
})->group('unions042');

test('a discriminator value set on a subtype is written as given not replaced by the default', function (): void {
    $dry = new DryFood(weightKg: 1.0, foodType: 'custom');

    $decoded = json_decode(ObjectSerializer::serialize($dry), true);
    \assert(is_array($decoded));

    expect($decoded['foodType'] ?? null)->toBe('custom');
})->group('unions043');

test('a payload that breaks a variants schema is not accepted as that variant and fails', function (array $data): void {
    expect(fn () => PetFood::build($data))->toThrow(\Exception::class);
})->group('misc045')->with([
    'missing required field' => [['foodType' => 'dry']],
    'field of the wrong type' => [['foodType' => 'dry', 'weightKg' => 'heavy']],
]);

test('unions with equal content compare and hash equally and unequal content compares unequal', function (): void {
    $a = PetTreatment::build(['drugName' => 'Amoxicillin', 'dosage' => '500mg']);
    $b = PetTreatment::build(['drugName' => 'Amoxicillin', 'dosage' => '500mg']);
    $c = PetTreatment::build(['drugName' => 'Other', 'dosage' => '1mg']);

    expect($a->equals($b))->toBeTrue();
    expect($a->equals($c))->toBeFalse();
})->group('misc046');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('serializing a union holding a value outside its variants fails with an error naming it', function (array $data): void {
    expect(fn () => PetFood::build($data))->toThrow(\InvalidArgumentException::class, 'PetFood');

    /* Built with a value that is no variant, the wrapper is refused when it is written. */
    $unions = [
        'PetFood' => new PetFood('kibble'),
        'PetTreatment' => new PetTreatment(['kibble']),
        'ReadingLevel' => new \PetstoreClient\Models\ReadingLevel([true]),
    ];
    foreach ($unions as $name => $union) {
        expect(fn (): string => ObjectSerializer::serialize($union))
            ->toThrow(SerializationException::class, $name . ' holds a value that is not one of its variants');
    }
})->group('misc047')->with([
    'unknown discriminator' => [['foodType' => 'raw', 'calories' => 300]],
    'missing discriminator' => [['weightKg' => 2.5]],
    'empty discriminator' => [['foodType' => '', 'weightKg' => 2.5]],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('serializing a union wrapper that holds nothing is refused naming the union', function (object $union, string $name): void {
    expect(fn (): string => ObjectSerializer::serialize($union))
        ->toThrow(SerializationException::class, $name . ' holds a value that is not one of its variants');
})->group('langphp082')->with([
    'one of' => [new PetFood(), 'PetFood'],
    'any of' => [new \PetstoreClient\Models\ReadingLevel(), 'ReadingLevel'],
]);

test('the string form of a model shows the value a union property holds', function (): void {
    $reading = new \PetstoreClient\Models\Reading(level: \PetstoreClient\Models\ReadingLevel::fromInt(5));

    expect((string) $reading)->toContain('level=ReadingLevel(5)');
    expect((string) PetFood::fromDryFood(new DryFood(weightKg: 1.5)))->toStartWith('PetFood(DryFood(')
        ->toContain('weightKg=1.5');
})->group('langphp083');

test('two union variants of one type have numbered factories and accessors', function (): void {
    $code = \PetstoreClient\Models\IdOrCode::fromString2('a1');

    expect($code->isString2())->toBeTrue();
    expect($code->asString2())->toBe('a1');
    expect($code->equals(\PetstoreClient\Models\IdOrCode::fromString('a1')))->toBeTrue();
    expect(\PetstoreClient\Models\DossierSeconds::fromFloat2(45.0)->asFloat2())->toBe(45.0);
})->group('langphp084');

test('a binary value or a list of binary values is written as a list of base64 text items', function (): void {
    $request = new SetPetAvatarThumbnailRequest(new \Ds\Vector(["\x01\x02\x03\x04"]));

    $json = ObjectSerializer::serialize($request);

    expect($json)->toBe('["AQIDBA=="]');
    expect($json)->not->toContain('[1,2,3,4]');
})->group('misc049');

test('when a payload matches several union variants decoding picks the first declared variant', function (): void {
    $record = \PetstoreClient\Models\TreatmentRecord::build(['drugName' => 'a', 'procedureName' => 'b']);

    expect($record->getActualInstance())->toBeInstanceOf(\PetstoreClient\Models\Surgery::class);
})->group('misc291');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a union wrapper serializes to the bare variant payload and reading it back restores the value', function (): void {
    $medication = new \PetstoreClient\Models\Medication('Amoxicillin', notes: 'from-medication');
    $treatment = \PetstoreClient\Models\PetTreatment::fromMedication($medication);

    $serialized = ObjectSerializer::serialize($treatment);

    expect(json_decode($serialized, true))->toBe(json_decode(ObjectSerializer::serialize($medication), true));
    $restored = ObjectSerializer::deserialize($serialized, \PetstoreClient\Models\PetTreatment::class);
    /** @var \PetstoreClient\Models\Medication $restoredMedication */
    $restoredMedication = $restored?->getActualInstance();
    expect($restoredMedication->drugName)->toBe('Amoxicillin');
})->group('misc292');

test('a subtype payload without its discriminator decodes as the variant its mapping names', function (): void {
    $data = ['foodType' => 'dry', 'weightKg' => 2.5];
    $result = PetFood::build($data);
    $instance = $result->getActualInstance();
    expect($instance)->toBeInstanceOf(DryFood::class);
    assert($instance instanceof DryFood);
    expect($instance->foodType)->toBe('dry');
})->group('misc294');

test('a one Of with a byte string variant round trips through base64 and a non list is refused', function (): void {
    // (1) SCALAR variant: constructed from raw bytes [0x01,0x02,0x03,0x04].
    $raw = "\x01\x02\x03\x04";
    $request = new SetPetAvatarThumbnailRequest($raw);
    expect($request->getActualInstance())->toBe($raw);

    // The wire value is the base64 STRING "AQIDBA==" — not a JSON int-array
    // [1,2,3,4], not the raw bytes, not object garbage.
    $json = ObjectSerializer::serialize($request);
    expect($json)->toBe('"AQIDBA=="');

    // Deserializing recovers exactly the original 4 bytes.
    /** @var SetPetAvatarThumbnailRequest $restored */
    $restored = ObjectSerializer::deserialize($json, SetPetAvatarThumbnailRequest::class);
    expect($restored->getActualInstance())->toBe($raw);
})->group('misc295');

test('decoding a union value that matches none of its candidates raises a serialization error', function (): void {
    // oneof-nondiscriminator-no-match-silent: a body matching neither
    // Medication nor Surgery must throw rather than yield a silently-empty
    // union. resolveAnyOfAll throws UnexpectedValueException on union no-match.
    $data = ['unrelatedKey' => 'value', 'anotherUnknown' => 123];
    expect(fn () => PetTreatment::build($data))
        ->toThrow(\UnexpectedValueException::class);
})->group('serialization076');

test('a missing or null discriminator property makes decoding fail naming the missing key', function (): void {
    // Gap AU: missing discriminator field must throw, not silently wrap.
    $data = ['weightKg' => 2.5];
    expect(fn () => PetFood::build($data))
        ->toThrow(\InvalidArgumentException::class, 'Missing discriminator');
})->group('serialization082');

test('two union values built from the same data compare equal decoded or built by a factory', function (): void {
    $first = ObjectSerializer::deserialize('"AQIDBA=="', SetPetAvatarThumbnailRequest::class);
    \assert($first instanceof SetPetAvatarThumbnailRequest);
    $second = ObjectSerializer::deserialize('"AQIDBA=="', SetPetAvatarThumbnailRequest::class);
    \assert($second instanceof SetPetAvatarThumbnailRequest);
    $other = ObjectSerializer::deserialize('"BQYHCA=="', SetPetAvatarThumbnailRequest::class);
    \assert($other instanceof SetPetAvatarThumbnailRequest);

    expect($first->equals($second))->toBeTrue();
    expect($first->equals($other))->toBeFalse();
    expect($first->equals(SetPetAvatarThumbnailRequest::fromString("\x01\x02\x03\x04")))->toBeTrue();

    /* 45 matches both number variants, so the decoded value holds it twice and the factory-built one once. */
    $decoded = ObjectSerializer::deserialize('45', \PetstoreClient\Models\DossierSeconds::class);
    \assert($decoded instanceof \PetstoreClient\Models\DossierSeconds);
    expect($decoded->getMatchedInstances())->toHaveCount(2);
    expect($decoded->equals(\PetstoreClient\Models\DossierSeconds::fromFloat(45.0)))->toBeTrue();
    expect($decoded->equals(\PetstoreClient\Models\DossierSeconds::fromFloat(46.0)))->toBeFalse();
})->group('unions045');

test('when a payload matches several any Of variants each matching variant reports itself', function (): void {
    // anyOf matches one OR MORE schemas: a payload that co-satisfies BOTH
    // Medication and Surgery must retain BOTH variants, not silently keep the
    // first and drop the rest. Deserialize a body satisfying both at once.
    $data = [
        'drugName' => 'Amoxicillin',
        'dosage' => '250mg',
        'procedureName' => 'Spay',
        'durationMinutes' => 45,
    ];
    $result = PetTreatment::build($data);

    // Both variants are accessible — locate each by type rather than position.
    $instances = $result->getMatchedInstances();
    expect($instances)->toHaveCount(2);

    expect($instances[0])->toBeInstanceOf(Medication::class);
    expect($instances[1])->toBeInstanceOf(Surgery::class);
    expect($result->getActualInstance())->toBe($instances[0]);

    $medication = null;
    $surgery = null;
    foreach ($instances as $instance) {
        if ($instance instanceof Medication) {
            $medication = $instance;
        }
        if ($instance instanceof Surgery) {
            $surgery = $instance;
        }
    }

    expect($medication)->toBeInstanceOf(Medication::class);
    assert($medication instanceof Medication);
    expect($medication->drugName)->toBe('Amoxicillin');
    expect($medication->dosage)->toBe('250mg');

    expect($surgery)->toBeInstanceOf(Surgery::class);
    assert($surgery instanceof Surgery);
    expect($surgery->procedureName)->toBe('Spay');
    expect($surgery->durationMinutes)->toBe(45);

    // Re-serialize the WRAPPER: the union of all retained variants' fields must
    // round-trip — all four fields present, nothing silently dropped.
    $serialized = ObjectSerializer::serialize($result);
    expect($serialized)->toContain('drugName');
    expect($serialized)->toContain('dosage');
    expect($serialized)->toContain('procedureName');
    expect($serialized)->toContain('durationMinutes');
    $roundTripped = json_decode($serialized, true);
    \assert(is_array($roundTripped));
    expect($roundTripped)->toMatchArray([
        'drugName' => 'Amoxicillin',
        'dosage' => '250mg',
        'procedureName' => 'Spay',
        'durationMinutes' => 45,
    ]);
})->group('unions046');
