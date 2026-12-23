# A rangoli made of letters
import math

size = 9
marks = " .:*oO@"

for y in range(-size, size + 1):
    line = ""
    for x in range(-size, size + 1):
        far = math.sqrt(x * x + y * y)
        turn = math.cos(6 * math.atan2(y, x))
        k = int((math.cos(far * 0.9) + turn + 2) * 1.6)
        line += marks[min(k, 6)] + " "
    print(line)

print()
for day in range(1, 4):
    print(f"Day {day}: {day * day} lamps")
