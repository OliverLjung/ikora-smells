*** Settings ***
Library    Collections
Library    String
Library    DateTime
*** Test Cases ***
Python Random Choice
    ${target}    Evaluate    __import__('random').Random(7).choice(['Actual Keyword'])
    Run Keyword    ${target}
Python Datetime Format
    ${target}    Evaluate    __import__('datetime').datetime(2024,1,2).strftime('%Y-%m-%d')
    Run Keyword    ${target}
Python Hash Digest
    ${target}    Evaluate    __import__('hashlib').sha256(b'hello').hexdigest()
    Run Keyword    ${target}
Python Decimal Index
    ${i}    Evaluate    int(__import__('decimal').Decimal('1'))
    @{targets}    Create List    Wrong Keyword    Actual Keyword
    Run Keyword    ${targets}[${i}]
Python Fraction Index
    ${i}    Evaluate    int(__import__('fractions').Fraction(2, 2))
    @{targets}    Create List    Wrong Keyword    Actual Keyword
    Run Keyword    ${targets}[${i}]
Python Operator Methodcaller
    ${target}    Evaluate    __import__('operator').methodcaller('title')('actual keyword')
    Run Keyword    ${target}
Python Partial Call
    ${target}    Evaluate    __import__('functools').partial(str.replace, 'Actual_Keyword', '_', ' ')()
    Run Keyword    ${target}
Python Counter
    ${target}    Evaluate    __import__('collections').Counter(['Actual Keyword']).most_common(1)[0][0]
    Run Keyword    ${target}
Python Dataclass Asdict
    ${target}    Evaluate    __import__('dataclasses').asdict(__import__('dataclasses').make_dataclass('D', [('name', str)])('Actual Keyword'))['name']
    Run Keyword    ${target}
Datetime Conversion
    ${target}    Convert Date    2024-01-02    result_format=%Y-%m-%d
    Run Keyword    ${target}
String Set Lines
    ${target}    Get Line    Actual Keyword\nWrong Keyword    0
    Run Keyword    ${target}
Python String Join Control
    ${target}    Evaluate    ' '.join(['Actual', 'Keyword'])
    Run Keyword    ${target}
Python Max Key
    ${target}    Evaluate    max(['Actual Keyword'], key=len)
    Run Keyword    ${target}
*** Keywords ***
Actual Keyword
    No Operation
Wrong Keyword
    Fail    Wrong target.
2024-01-02
    No Operation
2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824
    No Operation
