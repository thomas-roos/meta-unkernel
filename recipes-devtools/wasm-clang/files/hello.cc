// SPDX-License-Identifier: MIT
#include <iostream>
#include <stdexcept>
#include <thread>

int main()
{
	std::string s;

	std::thread([&] { s = "Hello"; }).join();
	try {
		throw std::runtime_error(s);
	} catch (const std::exception &e) {
		std::cout << e.what() << " C++" << std::endl;
	}
	return 0;
}
