*** Settings ***
Library    decorated_lib.py
*** Test Cases ***
08_decorated_return
    ${name}    Return Target
    Run Keyword    ${name}
