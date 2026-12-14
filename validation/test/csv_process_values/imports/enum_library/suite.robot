*** Test Cases ***
enum_library
    ${name}    Evaluate    __import__("enum").Enum("Choice", {"tool":"Tool.py"}).tool.value
    Import Library    ${CURDIR}/assets/${name}
    ${v}    Launch Action
    Should Be Equal    ${v}    reached
