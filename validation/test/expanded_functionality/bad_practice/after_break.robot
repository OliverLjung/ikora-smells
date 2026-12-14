*** Test Cases ***
Unreachable After Break
    FOR    ${x}    IN    a
        BREAK
        Missing Never Called
    END
